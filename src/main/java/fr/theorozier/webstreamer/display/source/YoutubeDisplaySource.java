package fr.theorozier.webstreamer.display.source;

import fr.theorozier.webstreamer.WebStreamerClientMod;
import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.playlist.Playlist;
import fr.theorozier.webstreamer.playlist.PlaylistQuality;
import fr.theorozier.webstreamer.youtube.YoutubeClient;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtString;

import java.net.*;

public class YoutubeDisplaySource implements DisplaySource {
    
    public static final String TYPE = "youtube";

    private String video;
    private String quality;
    // private PlaylistQuality quality;

    public YoutubeDisplaySource(YoutubeDisplaySource copy) {
        this.video = copy.video;
        this.quality = copy.quality;
        // this.quality = copy.quality;
    }
    
    public YoutubeDisplaySource() { }
    
    public void setChannelQuality(String video, String quality) {
        this.video = video;
        this.quality = quality;
    }

    public void clearChannelQuality() {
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
    public URI getUri() {
        if (this.video != null && this.quality != null) {
            try {
                Playlist playlist = WebStreamerClientMod.YOUTUBE_CLIENT.requestPlaylist(this.video);
                PlaylistQuality quality = playlist.getQuality(this.quality);
                return quality.uri();
            } catch (YoutubeClient.PlaylistException e) {
                WebStreamerMod.LOGGER.error("Failed to request youtube video", e);
            }
        }
        return null;
    }
    
    @Override
    public void resetUri() {
        if (this.video != null) {
            WebStreamerClientMod.YOUTUBE_CLIENT.forgetPlaylist(this.video);
            WebStreamerMod.LOGGER.info("Forget youtube playlist for video " + this.video);
        }
    }
    
    @Override
    public String getStatus() {
        return this.video;
    }
    
    @Override
    public void writeNbt(NbtCompound nbt) {
        if (this.video != null && this.quality != null) {
            nbt.putString("video", this.video);
            nbt.putString("quality", this.quality);
            //nbt.putString("url", this.quality.uri().toString());
        }
    }
    
    @Override
    public void readNbt(NbtCompound nbt) {
        if (
            nbt.get("video") instanceof NbtString video &&
            nbt.get("quality") instanceof NbtString quality /*&&
            nbt.get("url") instanceof NbtString urlRaw*/
        ) {
            try {
                // URI uri = URI.create(urlRaw.asString());
                this.video = video.asString();
                this.quality = quality.asString();
                // his.quality = new PlaylistQuality(quality.asString(), uri);
            } catch (IllegalArgumentException e) {
                e.printStackTrace();
            }
        }
    }

}
