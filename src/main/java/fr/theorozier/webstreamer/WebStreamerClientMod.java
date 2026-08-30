package fr.theorozier.webstreamer;

import fr.theorozier.webstreamer.display.render.DisplayBlockEntityRenderer;
import fr.theorozier.webstreamer.display.render.DisplayLayerManager;
import fr.theorozier.webstreamer.display.url.DisplayUrlManager;
import fr.theorozier.webstreamer.twitch.TwitchClient;
import fr.theorozier.webstreamer.youtube.YoutubeClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegLogCallback;

@Environment(EnvType.CLIENT)
public class WebStreamerClientMod implements ClientModInitializer {

    public static DisplayUrlManager DISPLAY_URLS;
    public static DisplayLayerManager DISPLAY_LAYERS;
    public static TwitchClient TWITCH_CLIENT;
    public static YoutubeClient YOUTUBE_CLIENT;

    @Override
    public void onInitializeClient() {

        BlockEntityRendererRegistry.register(WebStreamerMod.DISPLAY_BLOCK_ENTITY, DisplayBlockEntityRenderer::new);

        DISPLAY_URLS = new DisplayUrlManager();
        DISPLAY_LAYERS = new DisplayLayerManager();
        TWITCH_CLIENT = new TwitchClient();
        YOUTUBE_CLIENT = new YoutubeClient();

        // Layers are driven once per frame from the extraction pass, which runs on the render
        // thread just before block entities are submitted — the same cadence the old world render
        // hook provided, without needing a mixin.
        LevelExtractionEvents.END_EXTRACTION.register(context -> DISPLAY_LAYERS.tick());

        // Fired when the client render state is thrown away, notably on world change.
        InvalidateRenderStateCallback.EVENT.register(() -> DISPLAY_LAYERS.clear());

        FFmpegLogCallback.setLevel(avutil.AV_LOG_QUIET);

    }

}
