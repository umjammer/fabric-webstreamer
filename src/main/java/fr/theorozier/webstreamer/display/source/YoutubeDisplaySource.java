package fr.theorozier.webstreamer.display.source;

import fr.theorozier.webstreamer.WebStreamerClientMod;
import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.playlist.Playlist;
import fr.theorozier.webstreamer.playlist.PlaylistQuality;
import fr.theorozier.webstreamer.youtube.YoutubeClient;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.net.URI;

public class YoutubeDisplaySource implements DisplaySource {

    public static final String TYPE = "youtube";

    /** The video id, or any URL the user pasted; {@link YoutubeClient} normalizes it. */
    private String video;
    private String quality;

    public YoutubeDisplaySource(YoutubeDisplaySource copy) {
        this.video = copy.video;
        this.quality = copy.quality;
    }

    public YoutubeDisplaySource() { }

    public void setVideoQuality(String video, String quality) {
        this.video = video;
        this.quality = quality;
    }

    public void clearVideoQuality() {
        this.video = null;
        this.quality = null;
    }

    public String getVideo() {
        return video;
    }

    public String getQuality() {
        return quality;
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public StreamSpec getStream() {
        StreamSpec spec = this.resolve();
        // Google stops serving a video URL after roughly 23 MB, so anything longer than about a
        // minute at high quality needs replacement URLs part way through. Handing the stream a way
        // to ask for them keeps playback going without restarting the video.
        return spec == null ? null : spec.withRefresher(this::refresh);
    }

    private StreamSpec resolve() {
        if (this.video != null && this.quality != null) {
            try {
                Playlist playlist = WebStreamerClientMod.YOUTUBE_CLIENT.requestPlaylist(this.video);
                PlaylistQuality quality = playlist.getQuality(this.quality);
                return quality == null ? null : quality.toStreamSpec();
            } catch (YoutubeClient.PlaylistException e) {
                WebStreamerMod.LOGGER.error("Failed to request youtube video", e);
            }
        }
        return null;
    }

    /** Drop the cached answer and resolve again, yielding freshly issued URLs for the same quality. */
    private StreamSpec refresh() {
        if (this.video == null) {
            return null;
        }
        WebStreamerClientMod.YOUTUBE_CLIENT.forgetPlaylist(this.video);
        return this.resolve();
    }

    @Override
    public void resetUri() {
        if (this.video != null) {
            // The HLS manifest URLs YouTube hands out expire, so the whole playlist has to be
            // re-resolved rather than reused when a layer reports itself lost.
            WebStreamerClientMod.YOUTUBE_CLIENT.forgetPlaylist(this.video);
            WebStreamerMod.LOGGER.info("Forget youtube playlist for video {}", this.video);
        }
    }

    @Override
    public String getStatus() {
        return this.video + " / " + this.quality;
    }

    @Override
    public void write(ValueOutput output) {
        if (this.video != null && this.quality != null) {
            output.putString("video", this.video);
            output.putString("quality", this.quality);
        }
    }

    @Override
    public void read(ValueInput input) {
        input.getString("video").ifPresent(video -> this.video = video);
        input.getString("quality").ifPresent(quality -> this.quality = quality);
    }

}
