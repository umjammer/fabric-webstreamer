package fr.theorozier.webstreamer.display.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import fr.theorozier.webstreamer.WebStreamerClientMod;
import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.display.DisplayBlockEntity;
import fr.theorozier.webstreamer.display.url.DisplayUrl;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

@Environment(EnvType.CLIENT)
public class DisplayBlockEntityRenderer implements BlockEntityRenderer<DisplayBlockEntity, DisplayRenderState> {

    private static final Component NO_LAYER_AVAILABLE_TEXT = Component.translatable("gui.webstreamer.display.status.noLayerAvailable");
    private static final Component UNKNOWN_FORMAT_TEXT = Component.translatable("gui.webstreamer.display.status.unknownFormat");
    private static final Component NO_URL_TEXT = Component.translatable("gui.webstreamer.display.status.noUrl");

    /** Colour of the highlight drawn around displays while holding a display item. */
    private static final int OUTLINE_COLOR = ARGB.colorFromFloat(1f, 235 / 255f, 168 / 255f, 0f);

    private final Font font;

    @SuppressWarnings("unused")
    public DisplayBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.font();
    }

    @Override
    public DisplayRenderState createRenderState() {
        return new DisplayRenderState();
    }

    @Override
    public void extractRenderState(DisplayBlockEntity entity, DisplayRenderState state, float partialTicks,
                                   Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {

        BlockEntityRenderState.extractBase(entity, state, breakProgress);

        // The video quad provides its own light; the block itself is invisible.
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        state.facing = entity.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        state.renderType = null;
        state.statusText = null;
        state.outlineShape = null;

        DisplayRenderData renderData = (DisplayRenderData) entity.getRenderData();
        DisplayLayerManager layerManager = WebStreamerClientMod.DISPLAY_LAYERS;

        DisplayUrl url = renderData.getUrl(layerManager.getResources().getExecutor());

        Player player = Minecraft.getInstance().player;
        if (player != null && isHoldingDisplay(player)) {
            state.outlineShape = entity.getBlockState().getShape(entity.getLevel(), entity.getBlockPos());
            state.statusText = Component.literal(entity.getSource().getStatus());
        }

        if (url == null) {
            state.statusText = NO_URL_TEXT;
            return;
        }

        try {

            DisplayLayer layer = layerManager.getLayerForUrl(url);

            if (layer.isLost()) {
                // Each time a display gets here and the layer is lost, we request a URL reset for
                // the render data. With Twitch and YouTube sources it should re-fetch a new URL.
                entity.resetSourceUri();
                return;
            }

            layer.markUsed();

            BlockPos pos = entity.getBlockPos();
            layer.pushAudioSource(pos, (float) Vec3.atCenterOf(pos).distanceTo(cameraPosition),
                    entity.getAudioDistance(), entity.getAudioVolume());

            state.renderType = layer.getRenderType();
            state.widthStart = renderData.getWidthOffset();
            state.heightStart = renderData.getHeightOffset();
            state.widthEnd = state.widthStart + entity.getWidth();
            state.heightEnd = state.heightStart + entity.getHeight();

        } catch (DisplayLayerManager.OutOfLayerException e) {
            state.statusText = NO_LAYER_AVAILABLE_TEXT;
        } catch (DisplayLayerManager.UnknownFormatException e) {
            state.statusText = UNKNOWN_FORMAT_TEXT;
        }

    }

    private static boolean isHoldingDisplay(Player player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (player.getItemBySlot(slot).is(WebStreamerMod.DISPLAY_ITEM)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void submit(DisplayRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {

        if (state.outlineShape != null) {
            collector.submitShapeOutline(poseStack, state.outlineShape, RenderTypes.lines(), OUTLINE_COLOR, 1f, false);
        }

        if (state.renderType != null) {
            this.submitVideoQuad(state, poseStack, collector);
        }

        if (state.statusText != null) {
            this.submitStatusText(state, poseStack, collector);
        }

    }

    private void submitVideoQuad(DisplayRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {

        // Width/Height start and end coords.
        final float ws = state.widthStart;
        final float hs = state.heightStart;
        final float we = state.widthEnd;
        final float he = state.heightEnd;
        final int light = state.lightCoords;

        collector.submitCustomGeometry(poseStack, state.renderType, (pose, buffer) -> {
            switch (state.facing) {
                case NORTH -> {
                    quadVertex(buffer, pose, we, hs, 0.95f, 0, 1, light);
                    quadVertex(buffer, pose, ws, hs, 0.95f, 1, 1, light);
                    quadVertex(buffer, pose, ws, he, 0.95f, 1, 0, light);
                    quadVertex(buffer, pose, we, he, 0.95f, 0, 0, light);
                }
                case SOUTH -> {
                    quadVertex(buffer, pose, ws, hs, 0.05f, 0, 1, light);
                    quadVertex(buffer, pose, we, hs, 0.05f, 1, 1, light);
                    quadVertex(buffer, pose, we, he, 0.05f, 1, 0, light);
                    quadVertex(buffer, pose, ws, he, 0.05f, 0, 0, light);
                }
                case EAST -> {
                    quadVertex(buffer, pose, 0.05f, hs, we, 0, 1, light);
                    quadVertex(buffer, pose, 0.05f, hs, ws, 1, 1, light);
                    quadVertex(buffer, pose, 0.05f, he, ws, 1, 0, light);
                    quadVertex(buffer, pose, 0.05f, he, we, 0, 0, light);
                }
                case WEST -> {
                    quadVertex(buffer, pose, 0.95f, hs, ws, 0, 1, light);
                    quadVertex(buffer, pose, 0.95f, hs, we, 1, 1, light);
                    quadVertex(buffer, pose, 0.95f, he, we, 1, 0, light);
                    quadVertex(buffer, pose, 0.95f, he, ws, 0, 0, light);
                }
                default -> { }
            }
        });

    }

    /** Emit one vertex in the entity vertex format the render type expects. */
    private static void quadVertex(VertexConsumer buffer, PoseStack.Pose pose,
                                   float x, float y, float z, float u, float v, int light) {
        buffer.addVertex(pose, x, y, z)
                .setColor(-1)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0f, 0f, 1f);
    }

    private void submitStatusText(DisplayRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {

        poseStack.pushPose();

        final float scaleFactor = 128f;
        final float scale = 1f / scaleFactor;
        final float halfWidth = this.font.width(state.statusText) / scaleFactor / 2f;
        final float halfHeight = this.font.lineHeight / scaleFactor / 2f;

        switch (state.facing) {
            case NORTH -> poseStack.translate(0.5f + halfWidth, 0.5f + halfHeight, 0.85f);
            case SOUTH -> {
                poseStack.mulPose(Axis.YP.rotationDegrees(180));
                poseStack.translate(-0.5f + halfWidth, 0.5f + halfHeight, -0.15f);
            }
            case EAST -> {
                poseStack.mulPose(Axis.YP.rotationDegrees(270));
                poseStack.translate(0.5f + halfWidth, 0.5f + halfHeight, -0.15f);
            }
            case WEST -> {
                poseStack.mulPose(Axis.YP.rotationDegrees(90));
                poseStack.translate(-0.5f + halfWidth, 0.5f + halfHeight, 0.85f);
            }
            default -> { }
        }

        poseStack.scale(-scale, -scale, 1f);
        collector.submitText(poseStack, 0f, 0f, state.statusText.getVisualOrderText(), false,
                Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, 0xFFFFFFFF, 0xBB222222, 0);

        poseStack.popPose();

    }

}
