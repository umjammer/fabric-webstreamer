package fr.theorozier.webstreamer.display.url;

import fr.theorozier.webstreamer.display.source.StreamSpec;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.net.URI;

@Environment(EnvType.CLIENT)
public record DisplayUrl(StreamSpec stream, int id) {

    /** The stream's primary URL, which also identifies it. */
    public URI uri() {
        return this.stream.video();
    }

    public URI getContextUri(String path) {
        return this.uri().resolve(path);
    }

    @Override
    public String toString() {
        return this.id + "#" + this.uri();
    }

}
