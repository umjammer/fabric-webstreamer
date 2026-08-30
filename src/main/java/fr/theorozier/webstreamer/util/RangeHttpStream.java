package fr.theorozier.webstreamer.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * <p>A seekable {@link InputStream} over an HTTP resource, fetched in fixed-size chunks with
 * <b>closed</b> byte ranges.</p>
 *
 * <p>This exists because Google's video servers refuse an open-ended {@code Range: bytes=0-} with
 * 403 for adaptive streams, while FFmpeg's own HTTP client always asks for exactly that. Doing the
 * transfer here and handing FFmpeg a plain stream side-steps the problem entirely.</p>
 *
 * <p>Redirects are followed by hand rather than by the HTTP client, because the JDK client drops the
 * {@code Range} header when it follows one — which would turn the request back into the open-ended
 * form the server rejects. The resolved host is remembered for subsequent chunks.</p>
 *
 * <p>Google also limits how much it will hand over in one response, and that limit tightens the
 * further into the file the request reaches: a range that is served near the start is refused with
 * 403 further in, while a smaller one at the same offset succeeds. The chunk size therefore backs
 * off on refusal rather than being fixed. Should even the smallest chunk be refused, the supplied
 * refresher is asked for a replacement URL and reading carries on at the same offset.</p>
 *
 * <p>Not thread safe: a stream belongs to the one decoder reading it.</p>
 */
public class RangeHttpStream extends InputStream {

	private static final int INITIAL_CHUNK_SIZE = 1 << 18;
	private static final int MIN_CHUNK_SIZE = 1 << 15;
	private static final int MAX_REDIRECTS = 6;
	private static final Duration TIMEOUT = Duration.ofSeconds(15);

	private final HttpClient httpClient;
	private final long length;
	/** Supplies a replacement URL for the same bytes, or null if this stream cannot be refreshed. */
	private final Supplier<URI> refresher;

	/** The URL currently being read; replaced wholesale when the server stops honouring it. */
	private URI origin;
	/** Current target; updated in place as redirects resolve, so later chunks skip the hops. */
	private URI target;

	/** Backed off whenever the server refuses a range, since the ceiling drops as the offset grows. */
	private int chunkSize = INITIAL_CHUNK_SIZE;

	private byte[] buffer = new byte[0];
	/** Absolute offset of {@code buffer[0]} within the resource. */
	private long chunkStart;
	private int bufferPos;
	private int bufferLen;
	private long markPos;

	public RangeHttpStream(HttpClient httpClient, URI uri, long length, Supplier<URI> refresher) {
		this.httpClient = httpClient;
		this.origin = uri;
		this.target = uri;
		this.length = length;
		this.refresher = refresher;
	}

	/** Absolute offset of the next byte to be returned. */
	private long position() {
		return this.chunkStart + this.bufferPos;
	}

	private void seek(long position) {
		this.chunkStart = position;
		this.bufferPos = 0;
		this.bufferLen = 0;
	}

	/** Fetch the chunk starting at the current position. @return false at end of resource. */
	private boolean fill() throws IOException {

		long start = this.position();
		if (start >= this.length) {
			return false;
		}

		long end = Math.min(start + this.chunkSize, this.length) - 1;

		try {
			for (int hop = 0, recovery = 0; hop < MAX_REDIRECTS + 12; hop++) {

				HttpRequest request = HttpRequest.newBuilder(this.target)
						.header("Range", "bytes=" + start + "-" + end)
						.timeout(TIMEOUT)
						.GET()
						.build();

				HttpResponse<byte[]> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
				int status = response.statusCode();

				if (status == 200 || status == 206) {
					this.buffer = response.body();
					this.chunkStart = start;
					this.bufferPos = 0;
					this.bufferLen = this.buffer.length;
					return this.bufferLen > 0;
				}

				if (status >= 300 && status < 400) {
					String location = response.headers().firstValue("Location")
							.orElseThrow(() -> new IOException("redirect without a location"));
					this.target = this.target.resolve(location);
					continue;
				}

				if (status == 403 || status == 410) {

					// A host we were redirected to can stop honouring the URL, so try the address we
					// were given before concluding anything about the range itself.
					if (recovery == 0 && !this.target.equals(this.origin)) {
						this.target = this.origin;
						recovery = 1;
						continue;
					}

					// Ask for less. This is the usual reason for a refusal deep into a large file.
					if (this.chunkSize > MIN_CHUNK_SIZE) {
						this.chunkSize = Math.max(MIN_CHUNK_SIZE, this.chunkSize / 4);
						end = Math.min(start + this.chunkSize, this.length) - 1;
						continue;
					}

					// Even the smallest range is refused: the URL itself is spent, so replace it.
					if (recovery <= 1 && this.refresher != null) {
						URI replacement = this.refresher.get();
						if (replacement != null) {
							this.origin = replacement;
							this.target = replacement;
							this.chunkSize = INITIAL_CHUNK_SIZE;
							recovery = 2;
							continue;
						}
					}

				}

				throw new IOException("HTTP " + status + " for bytes=" + start + "-" + end);

			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(e);
		}

		throw new IOException("too many redirects");

	}

	@Override
	public int read() throws IOException {
		if (this.bufferPos >= this.bufferLen && !this.fill()) {
			return -1;
		}
		return this.buffer[this.bufferPos++] & 0xFF;
	}

	@Override
	public int read(byte[] dst, int off, int len) throws IOException {
		if (len == 0) {
			return 0;
		}
		if (this.bufferPos >= this.bufferLen && !this.fill()) {
			return -1;
		}
		int n = Math.min(len, this.bufferLen - this.bufferPos);
		System.arraycopy(this.buffer, this.bufferPos, dst, off, n);
		this.bufferPos += n;
		return n;
	}

	@Override
	public long skip(long n) {
		if (n <= 0) {
			return 0;
		}
		long start = this.position();
		// Saturating: FFmpeg probes the length with skip(Long.MAX_VALUE), which a plain addition
		// would overflow into a negative position and then spin forever.
		long dest = (n > this.length - start) ? this.length : start + n;
		this.seek(dest);
		return dest - start;
	}

	@Override
	public int available() {
		return this.bufferLen - this.bufferPos;
	}

	@Override
	public boolean markSupported() {
		return true;
	}

	@Override
	public synchronized void mark(int readLimit) {
		this.markPos = this.position();
	}

	@Override
	public synchronized void reset() {
		this.seek(this.markPos);
	}

}
