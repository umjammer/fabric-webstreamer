package fr.theorozier.webstreamer.display.source;

import fr.theorozier.webstreamer.WebStreamerMod;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.net.URI;

public class RawDisplaySource implements DisplaySource {

    public static final String TYPE = "raw";

    private URI uri;

    public RawDisplaySource(RawDisplaySource copy) {
        this.uri = copy.uri;
    }

    public RawDisplaySource() { }

    public void setUri(URI uri) {
        this.uri = uri;
    }

    /** The configured URL, for the configuration screen to show back. */
    public URI getUri() {
        return this.uri;
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public StreamSpec getStream() {
        return this.uri == null ? null : new StreamSpec(this.uri);
    }

    @Override
    public void resetUri() {

    }

    @Override
    public String getStatus() {
        return String.valueOf(this.uri);
    }

    @Override
    public void write(ValueOutput output) {
        if (this.uri != null) {
            output.putString("url", this.uri.toString());
        }
    }

    @Override
    public void read(ValueInput input) {
        input.getString("url").ifPresent(raw -> {
            try {
                this.uri = URI.create(raw);
            } catch (IllegalArgumentException e) {
                WebStreamerMod.LOGGER.warn("Malformed raw display URL: {}", raw, e);
            }
        });
    }

}
