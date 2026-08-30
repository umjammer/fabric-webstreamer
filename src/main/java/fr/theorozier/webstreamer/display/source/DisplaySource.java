package fr.theorozier.webstreamer.display.source;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;

import java.net.URI;

public interface DisplaySource {

    String getType();

    URI getUri();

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
