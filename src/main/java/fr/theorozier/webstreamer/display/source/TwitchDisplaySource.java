package fr.theorozier.webstreamer.display.source;

import fr.theorozier.webstreamer.WebStreamerClientMod;
import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.playlist.Playlist;
import fr.theorozier.webstreamer.playlist.PlaylistQuality;
import fr.theorozier.webstreamer.twitch.TwitchClient;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.net.URI;

public class TwitchDisplaySource implements DisplaySource {

    public static final String TYPE = "twitch";

    private String channel;
    private String quality;

    public TwitchDisplaySource(TwitchDisplaySource copy) {
        this.channel = copy.channel;
        this.quality = copy.quality;
    }

    public TwitchDisplaySource() { }

    public void setChannelQuality(String channel, String quality) {
        this.channel = channel;
        this.quality = quality;
    }

    public void clearChannelQuality() {
        this.channel = null;
        this.quality = null;
    }

    public String getChannel() {
        return channel;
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
        if (this.channel != null && this.quality != null) {
            try {
                Playlist playlist = WebStreamerClientMod.TWITCH_CLIENT.requestPlaylist(this.channel);
                PlaylistQuality quality = playlist.getQuality(this.quality);
                return quality == null ? null : quality.toStreamSpec();
            } catch (TwitchClient.PlaylistException e) {
                WebStreamerMod.LOGGER.error("Failed to request twitch channel", e);
            }
        }
        return null;
    }

    @Override
    public void resetUri() {
        if (this.channel != null) {
            WebStreamerClientMod.TWITCH_CLIENT.forgetPlaylist(this.channel);
            WebStreamerMod.LOGGER.info("Forget twitch playlist for channel {}", this.channel);
        }
    }

    @Override
    public String getStatus() {
        return this.channel + " / " + this.quality;
    }

    @Override
    public void write(ValueOutput output) {
        if (this.channel != null && this.quality != null) {
            output.putString("channel", this.channel);
            output.putString("quality", this.quality);
        }
    }

    @Override
    public void read(ValueInput input) {
        input.getString("channel").ifPresent(channel -> this.channel = channel);
        input.getString("quality").ifPresent(quality -> this.quality = quality);
    }

}
