package fr.theorozier.webstreamer.display.source;

import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.util.function.Supplier;

/**
 * <p>Where a display should get its pictures from.</p>
 *
 * <p>Most sources are a single URL — an HLS playlist or a still image. YouTube's regular videos are
 * the exception: above 360p it only offers <i>adaptive</i> streams, where picture and sound are
 * separate downloads that have to be decoded side by side. Such a source carries both, along with
 * the byte lengths, which are needed because those URLs are only served for closed byte ranges.</p>
 *
 * @param video       The video (or muxed, or playlist) URL. Never null; also identifies the stream.
 * @param audio       The separate audio URL, or null when {@link #video} already carries the sound.
 * @param videoLength Byte length of the video stream, or 0 when unknown.
 * @param audioLength Byte length of the audio stream, or 0 when unknown.
 * @param refresher   Produces a fresh spec for the same content, or null when the URLs never go
 *                    stale. Google's video URLs stop serving after roughly 23 MB, so a long video
 *                    has to be handed replacement URLs part way through; playback continues at the
 *                    same byte offset because the replacement addresses the identical file.
 */
public record StreamSpec(URI video, @Nullable URI audio, long videoLength, long audioLength,
                         @Nullable Supplier<StreamSpec> refresher) {

    public StreamSpec(URI video, @Nullable URI audio, long videoLength, long audioLength) {
        this(video, audio, videoLength, audioLength, null);
    }

    public StreamSpec(URI video) {
        this(video, null, 0, 0, null);
    }

    public StreamSpec withRefresher(Supplier<StreamSpec> refresher) {
        return new StreamSpec(this.video, this.audio, this.videoLength, this.audioLength, refresher);
    }

    /** @return True when picture and sound arrive as two separate streams. */
    public boolean isAdaptive() {
        return this.audio != null;
    }

}
