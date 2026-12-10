package fr.theorozier.webstreamer.display.render;

import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.display.url.DisplayUrl;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;

@Environment(EnvType.CLIENT)
public abstract class DisplayLayer {

	/** The timeout for a layer to be considered unused */
	protected static final long LAYER_UNUSED_TIMEOUT = 15L * 1000000000L;

	// Common //
	protected final DisplayUrl url;
	protected final DisplayLayerResources res;
	protected final DisplayTexture tex;

	/** Identifier this layer's texture is registered under, so render types can resolve it. */
	private final Identifier textureId;
	private final RenderType renderType;

	// Timing //
	/** Time in nanoseconds (monotonic) of the last use. */
	protected long lastUse = 0;

	public DisplayLayer(DisplayUrl url, DisplayLayerResources res) {

		this.url = url;
		this.res = res;

		this.textureId = WebStreamerMod.id("display/" + Integer.toHexString(url.id()));
		this.tex = new DisplayTexture(this.textureId.toString());

		// Render types resolve their sampler through the texture manager, so the streaming texture
		// has to live there under a stable, per-layer identifier. The external provider hands the
		// manager our handle as is and leaves its lifetime to us.
		Minecraft.getInstance().getTextureManager().registerProvider(this.textureId,
				new ExternalTextureProvider(this.tex, (id, dir) -> { }));

		// Built from the entity pipeline rather than a custom one so that no extra shader has to be
		// shipped; the quad is submitted fullbright, which makes the lightmap a no-op.
		this.renderType = RenderType.create("webstreamer_display",
				RenderSetup.nonOitBuilder(RenderPipelines.entity(
						new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.SOLID, null)))
						.withTexture("Sampler0", this.textureId)
						.useLightmap()
						.useOverlay()
						.createRenderSetup());

		WebStreamerMod.LOGGER.info(makeLog("Allocate display layer for {}"), this.url);

	}

	/** Called when the display layer is being freed, before garbage collection. */
	protected void free() {
		WebStreamerMod.LOGGER.info(makeLog("Free display layer for {}"), this.url);
		Minecraft.getInstance().getTextureManager().release(this.textureId);
		this.tex.close();
	}

	/** Called on each reader tick. */
	protected abstract void tick();

	/** Called for each display position and configuration. */
	@SuppressWarnings("unused")
	public void pushAudioSource(Vec3i pos, float dist, float audioDistance, float audioVolume) { }

	/** Mark this layer as used by the current frame, keeping it out of the cleanup pass. */
	public void markUsed() {
		this.lastUse = System.nanoTime();
	}

	/**
	 * Check if this layer is unused for too long, in such case
	 * @param now The reference timestamp (monotonic nanoseconds from {@link System#nanoTime()}).
	 * @return True if the layer is unused for too long.
	 */
	public boolean isUnused(long now) {
		return now - this.lastUse >= LAYER_UNUSED_TIMEOUT;
	}

	/**
	 * @return True if this layer should be lost while currently used.
	 */
	public boolean isLost() {
		return false;
	}

	protected String makeLog(String message) {
		return String.format("[%s:%08X] ", this.getClass().getSimpleName(), this.url.uri().hashCode()) + message;
	}

	public RenderType getRenderType() {
		return this.renderType;
	}

}
