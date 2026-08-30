package fr.theorozier.webstreamer.display.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Everything the display renderer needs to hand from the extraction pass to the submit pass.
 * Extraction runs on the main thread and is the only place allowed to touch the layer manager,
 * so the render type resolved there is carried over rather than looked up again while submitting.
 */
@Environment(EnvType.CLIENT)
public class DisplayRenderState extends BlockEntityRenderState {

	public Direction facing = Direction.NORTH;

	/** Non-null when a video frame is available to draw. */
	public @Nullable RenderType renderType;

	/** Quad corners, in block space: width start/end and height start/end. */
	public float widthStart;
	public float widthEnd;
	public float heightStart;
	public float heightEnd;

	/** Non-null when a status message should be drawn instead of, or on top of, the video. */
	public @Nullable Component statusText;

	/** Non-null when the display outline should be highlighted for a player holding a display. */
	public @Nullable VoxelShape outlineShape;

}
