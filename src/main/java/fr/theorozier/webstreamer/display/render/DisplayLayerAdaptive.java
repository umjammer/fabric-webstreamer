package fr.theorozier.webstreamer.display.render;

import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.display.audio.AudioStreamingBuffer;
import fr.theorozier.webstreamer.display.audio.AudioStreamingSource;
import fr.theorozier.webstreamer.display.url.DisplayUrl;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.Vec3i;

import fr.theorozier.webstreamer.display.source.StreamSpec;

import java.net.URI;
import java.nio.ShortBuffer;
import java.util.function.Supplier;

/**
 * <p>Plays a video whose picture and sound arrive as two separate continuous streams, which is how
 * YouTube serves regular videos above 360p.</p>
 *
 * <p>Both streams are decoded on their own threads (see {@link StreamDecoder}) and pulled together
 * here against a single wall clock, which is what keeps them in sync: each stream carries its own
 * presentation timestamps on a common timeline, so playing whatever has reached the current elapsed
 * time keeps them aligned without either side driving the other.</p>
 *
 * <p>When the video runs out it starts again, so a display keeps showing something.</p>
 */
@Environment(EnvType.CLIENT)
public class DisplayLayerAdaptive extends DisplayLayer {

	/** How far ahead of the picture audio may be queued, in microseconds. */
	private static final long AUDIO_LOOKAHEAD_US = 500_000L;
	/** Grace period before a stalled stream is restarted, in nanoseconds. */
	private static final long STALL_TIMEOUT = 20L * 1000000000L;

	private final AudioStreamingSource audioSource;
	private ShortBuffer audioConversionBuffer;

	private StreamDecoder video;
	private StreamDecoder audio;

	/** Monotonic nanoseconds when playback of the current pass began, or 0 before it starts. */
	private long playbackStart;
	/** Set when the streams can no longer be read, so the display re-resolves its source. */
	private boolean lost;
	/** Last time progress was made, used to notice a wedged stream. */
	private long lastProgress;

	private Vec3i nearestAudioPos;
	private float nearestAudioDist;
	private float nearestAudioDistance;
	private float nearestAudioVolume;

	public DisplayLayerAdaptive(DisplayUrl url, DisplayLayerResources res) {
		super(url, res);
		this.audioSource = new AudioStreamingSource();
		this.audioConversionBuffer = res.allocAudioBuffer();
		this.openStreams();
	}

	private void openStreams() {

		this.closeStreams();

		StreamSpec spec = this.url.stream();

		this.video = new StreamDecoder(this.res.getHttpClient(), spec.video(), spec.videoLength(),
				StreamDecoder.Kind.VIDEO, "video " + this.url.id(), this.refresher(StreamSpec::video));
		this.video.start();

		if (spec.audio() != null) {
			this.audio = new StreamDecoder(this.res.getHttpClient(), spec.audio(), spec.audioLength(),
					StreamDecoder.Kind.AUDIO, "audio " + this.url.id(), this.refresher(StreamSpec::audio));
			this.audio.start();
		}

		this.playbackStart = 0;
		this.lastProgress = System.nanoTime();

	}

	/**
	 * Build the callback a decoder uses when its URL stops serving. Both decoders re-resolve through
	 * the same source, each then taking the half of the fresh answer that belongs to it.
	 */
	private Supplier<URI> refresher(java.util.function.Function<StreamSpec, URI> half) {
		Supplier<StreamSpec> source = this.url.stream().refresher();
		if (source == null) {
			return null;
		}
		return () -> {
			StreamSpec fresh = source.get();
			if (fresh == null) {
				return null;
			}
			WebStreamerMod.LOGGER.info(makeLog("Refreshed a spent stream URL."));
			return half.apply(fresh);
		};
	}

	private void closeStreams() {
		if (this.video != null) {
			this.video.close();
			this.video = null;
		}
		if (this.audio != null) {
			this.audio.close();
			this.audio = null;
		}
	}

	@Override
	protected void free() {
		super.free();
		this.closeStreams();
		this.audioSource.free();
		if (this.audioConversionBuffer != null) {
			this.res.freeAudioBuffer(this.audioConversionBuffer);
			this.audioConversionBuffer = null;
		}
	}

	@Override
	public void pushAudioSource(Vec3i pos, float dist, float audioDistance, float audioVolume) {
		if (dist < this.nearestAudioDist) {
			this.nearestAudioPos = pos;
			this.nearestAudioDist = dist;
			this.nearestAudioDistance = audioDistance;
			this.nearestAudioVolume = audioVolume;
		}
	}

	private void resetAudioSource() {
		if (this.nearestAudioPos != null) {
			this.audioSource.setPosition(this.nearestAudioPos);
			this.audioSource.setAttenuation(this.nearestAudioDistance);
			this.audioSource.setVolume(this.nearestAudioVolume);
		} else {
			this.audioSource.stop();
		}
		this.nearestAudioPos = null;
		this.nearestAudioDist = Float.MAX_VALUE;
		this.nearestAudioDistance = 0f;
		this.nearestAudioVolume = 0f;
	}

	@Override
	protected void tick() {

		long now = System.nanoTime();

		if (this.video == null) {
			this.resetAudioSource();
			return;
		}

		// The clock only starts once the first picture is decoded, so that the time spent opening
		// the stream is not counted as playback and skipped over.
		if (this.playbackStart == 0) {
			if (this.video.peekVideo() == null) {
				if (this.video.isDrained() || now - this.lastProgress >= STALL_TIMEOUT) {
					this.lost = true;
				}
				this.resetAudioSource();
				return;
			}
			this.playbackStart = now;
			this.lastProgress = now;
		}

		long elapsedUs = (now - this.playbackStart) / 1000L;

		this.advanceVideo(elapsedUs, now);
		this.advanceAudio(elapsedUs);

		// A stream that failed or wedged is not restarted here: the URLs Google hands out expire,
		// so the display has to go back to the source for fresh ones. Reporting the layer as lost
		// is what triggers that. Only a clean run to the end loops in place.
		if (this.video.hasFailed() || now - this.lastProgress >= STALL_TIMEOUT) {
			this.lost = true;
		} else if (this.video.isDrained()) {
			this.restart("reached the end");
		}

		this.resetAudioSource();

	}

	/** Upload the newest picture that is due, dropping any older ones we did not get to in time. */
	private void advanceVideo(long elapsedUs, long now) {

		StreamDecoder.VideoFrame chosen = null;

		for (StreamDecoder.VideoFrame frame; (frame = this.video.peekVideo()) != null; ) {
			if (frame.timestampUs() > elapsedUs) {
				break;
			}
			this.video.pollVideo();
			if (chosen != null) {
				this.video.recycle(chosen);
			}
			chosen = frame;
		}

		if (chosen != null) {
			this.tex.uploadRgba(chosen.pixels(), chosen.width(), chosen.height(), chosen.stride());
			this.video.recycle(chosen);
			this.lastProgress = now;
		}

	}

	/** Queue sound that is due, slightly ahead of the picture so OpenAL never runs dry. */
	private void advanceAudio(long elapsedUs) {

		if (this.audio == null || this.audioConversionBuffer == null) {
			return;
		}

		for (StreamDecoder.AudioChunk chunk; (chunk = this.audio.peekAudio()) != null; ) {

			if (chunk.timestampUs() > elapsedUs + AUDIO_LOOKAHEAD_US) {
				break;
			}

			this.audio.pollAudio();

			if (chunk.channels() != 1 && chunk.channels() != 2) {
				continue;
			}

			this.audioConversionBuffer.clear();
			if (chunk.samples().length > this.audioConversionBuffer.capacity()) {
				// Longer than the shared conversion buffer can take; skipping it costs a few
				// milliseconds of sound rather than corrupting the stream.
				continue;
			}

			ShortBuffer raw = ShortBuffer.wrap(chunk.samples());
			AudioStreamingBuffer buffer = AudioStreamingBuffer.fromRawData(
					this.audioConversionBuffer, raw, chunk.channels(), chunk.sampleRate(), chunk.timestampUs());
			this.audioSource.queueBuffer(buffer);

		}

		this.audioSource.playFrom(elapsedUs);

	}

	private void restart(String reason) {
		WebStreamerMod.LOGGER.info(makeLog("Restarting the video (" + reason + ")."));
		this.audioSource.stop();
		this.openStreams();
	}

	@Override
	public boolean isLost() {
		return this.lost;
	}

}
