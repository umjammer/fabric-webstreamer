package fr.theorozier.webstreamer.display.render;

import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.util.RangeHttpStream;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * <p>Decodes one continuous stream on its own thread and hands the results to the render thread
 * through a small bounded queue.</p>
 *
 * <p>The bound is what paces the decoder: once the queue is full the thread blocks, so a long video
 * is never buffered further ahead than a few frames. Decoding happens off the render thread because,
 * unlike the short HLS segments the rest of the mod handles, these streams read continuously from
 * the network and a blocking read on the render thread would stutter the game.</p>
 *
 * <p>Pixel buffers are pooled and handed back by the consumer, since a single 1080p frame is 8 MiB
 * and allocating one per frame would thrash the heap.</p>
 */
@Environment(EnvType.CLIENT)
public class StreamDecoder implements AutoCloseable {

	public enum Kind { VIDEO, AUDIO }

	/** A decoded picture. {@link #pixels} is owned by the decoder and must be given back. */
	public record VideoFrame(ByteBuffer pixels, int width, int height, int stride, long timestampUs) { }

	/** Decoded interleaved 16 bit samples, still to be turned into an OpenAL buffer. */
	public record AudioChunk(short[] samples, int channels, int sampleRate, long timestampUs) { }

	/** Small enough to keep memory sane at 1080p, large enough to absorb network jitter. */
	private static final int VIDEO_QUEUE_CAPACITY = 3;
	private static final int AUDIO_QUEUE_CAPACITY = 32;

	private final HttpClient httpClient;
	private final URI uri;
	private final long length;
	private final Kind kind;
	private final String label;
	private final Supplier<URI> refresher;

	private final BlockingQueue<VideoFrame> videoQueue = new ArrayBlockingQueue<>(VIDEO_QUEUE_CAPACITY);
	private final BlockingQueue<AudioChunk> audioQueue = new ArrayBlockingQueue<>(AUDIO_QUEUE_CAPACITY);

	/** Recycled pixel buffers, only ever touched by the consumer and the decoder thread. */
	private final ArrayDeque<ByteBuffer> pixelPool = new ArrayDeque<>();

	private final AtomicReference<Throwable> failure = new AtomicReference<>();
	private volatile boolean finished;
	private volatile boolean closed;
	private Thread thread;

	public StreamDecoder(HttpClient httpClient, URI uri, long length, Kind kind, String label,
			Supplier<URI> refresher) {
		this.httpClient = httpClient;
		this.uri = uri;
		this.length = length;
		this.kind = kind;
		this.label = label;
		this.refresher = refresher;
	}

	public void start() {
		this.thread = new Thread(this::run, "WebStreamer Decoder " + this.label);
		this.thread.setDaemon(true);
		this.thread.start();
	}

	private void run() {

		FFmpegFrameGrabber grabber = null;

		try {

			InputStream input = new RangeHttpStream(this.httpClient, this.uri, this.length, this.refresher);
			grabber = new FFmpegFrameGrabber(input);
			if (this.kind == Kind.VIDEO) {
				// Decode straight to RGBA so FFmpeg's scaler does the colour conversion.
				grabber.setPixelFormat(avutil.AV_PIX_FMT_RGBA);
			}
			grabber.startUnsafe();

			while (!this.closed) {

				Frame frame = grabber.grab();
				if (frame == null) {
					break;
				}

				if (this.kind == Kind.VIDEO && frame.image != null
						&& frame.image[0] instanceof ByteBuffer source) {
					if (!this.offerVideo(frame, source)) {
						break;
					}
				} else if (this.kind == Kind.AUDIO && frame.samples != null
						&& frame.samples[0] instanceof ShortBuffer source) {
					if (!this.offerAudio(frame, source)) {
						break;
					}
				}

			}

			this.finished = true;

		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable t) {
			this.failure.set(t);
			this.finished = true;
			if (!this.closed) {
				WebStreamerMod.LOGGER.error("[{}] Stream decoder failed.", this.label, t);
			}
		} finally {
			if (grabber != null) {
				try {
					grabber.releaseUnsafe();
				} catch (Exception ignored) { }
			}
		}

	}

	/** Copy a decoded picture into a pooled buffer and queue it. @return false if we should stop. */
	private boolean offerVideo(Frame frame, ByteBuffer source) throws InterruptedException {

		int stride = frame.imageStride;
		int required = stride * frame.imageHeight;

		ByteBuffer pixels;
		synchronized (this.pixelPool) {
			pixels = this.pixelPool.poll();
		}
		if (pixels == null || pixels.capacity() < required) {
			pixels = ByteBuffer.allocateDirect(required);
		}

		pixels.clear();
		pixels.put(source.duplicate().limit(Math.min(source.limit(), source.position() + required)));
		pixels.flip();

		VideoFrame decoded = new VideoFrame(pixels, frame.imageWidth, frame.imageHeight, stride, frame.timestamp);
		return this.put(this.videoQueue, decoded);

	}

	private boolean offerAudio(Frame frame, ShortBuffer source) throws InterruptedException {
		short[] samples = new short[source.remaining()];
		source.duplicate().get(samples);
		return this.put(this.audioQueue,
				new AudioChunk(samples, frame.audioChannels, frame.sampleRate, frame.timestamp));
	}

	/** Block until there is room, but stay responsive to {@link #close()}. */
	private <T> boolean put(BlockingQueue<T> queue, T item) throws InterruptedException {
		while (!this.closed) {
			if (queue.offer(item, 200, TimeUnit.MILLISECONDS)) {
				return true;
			}
		}
		return false;
	}

	/** @return The next decoded picture, or null when none is ready yet. */
	public VideoFrame peekVideo() {
		return this.videoQueue.peek();
	}

	public VideoFrame pollVideo() {
		return this.videoQueue.poll();
	}

	/** Hand a consumed picture's buffer back for reuse. */
	public void recycle(VideoFrame frame) {
		synchronized (this.pixelPool) {
			if (this.pixelPool.size() < VIDEO_QUEUE_CAPACITY + 1) {
				this.pixelPool.add(frame.pixels());
			}
		}
	}

	public AudioChunk peekAudio() {
		return this.audioQueue.peek();
	}

	public AudioChunk pollAudio() {
		return this.audioQueue.poll();
	}

	/** True once the source is exhausted (or has failed) and every decoded item has been taken. */
	public boolean isDrained() {
		return this.finished && this.videoQueue.isEmpty() && this.audioQueue.isEmpty();
	}

	public boolean hasFailed() {
		return this.failure.get() != null;
	}

	/** What killed the decode thread, if anything. */
	public Throwable getFailure() {
		return this.failure.get();
	}

	@Override
	public void close() {
		this.closed = true;
		if (this.thread != null) {
			this.thread.interrupt();
		}
		this.videoQueue.clear();
		this.audioQueue.clear();
	}

}
