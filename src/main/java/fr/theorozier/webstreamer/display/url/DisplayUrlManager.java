package fr.theorozier.webstreamer.display.url;

import fr.theorozier.webstreamer.display.source.StreamSpec;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.net.URI;

@Environment(EnvType.CLIENT)
public class DisplayUrlManager {

    private final Object2IntArrayMap<URI> urlCache = new Object2IntArrayMap<>();
    private int counter = 0;

    /**
     * Assign a stable small id to a stream, so display layers can be cached per stream. Streams are
     * identified by their primary URL alone; the companion audio URL always travels with it.
     */
    public DisplayUrl allocUri(StreamSpec stream) {
        return new DisplayUrl(stream, this.urlCache.computeIfAbsent(stream.video(), key -> ++counter));
    }

}
