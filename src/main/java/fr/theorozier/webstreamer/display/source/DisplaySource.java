package fr.theorozier.webstreamer.display.source;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;


public interface DisplaySource {

    String getType();

    /** @return Where to read this display's stream from, or null when not configured. */
    StreamSpec getStream();

    void resetUri();

    String getStatus();

    void write(ValueOutput output);

    void read(ValueInput input);

    @NotNull
    static DisplaySource newSourceFromType(String type) {
        return switch (type) {
            case RawDisplaySource.TYPE -> new RawDisplaySource();
            case TwitchDisplaySource.TYPE -> new TwitchDisplaySource();
            case YoutubeDisplaySource.TYPE -> new YoutubeDisplaySource();
            default -> NullDisplaySource.INSTANCE;
        };
    }

}
