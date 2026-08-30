package fr.theorozier.webstreamer.display;

import fr.theorozier.webstreamer.WebStreamerMod;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

public class DisplayNetworking {

	public static final CustomPacketPayload.Type<DisplayUpdatePayload> DISPLAY_BLOCK_UPDATE =
			new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("webstreamer", "display_block_update"));

	/**
	 * The whole custom part of a display block entity, moved from the client that edited it back
	 * to the server so it can be persisted and re-broadcast to everyone.
	 */
	public record DisplayUpdatePayload(BlockPos pos, CompoundTag nbt) implements CustomPacketPayload {

		public static final StreamCodec<RegistryFriendlyByteBuf, DisplayUpdatePayload> CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC, DisplayUpdatePayload::pos,
				ByteBufCodecs.COMPOUND_TAG, DisplayUpdatePayload::nbt,
				DisplayUpdatePayload::new
		);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return DISPLAY_BLOCK_UPDATE;
		}

	}

	/** Register the payload type. Must run on both sides, before any packet is exchanged. */
	public static void registerPayload() {
		PayloadTypeRegistry.serverboundPlay().register(DISPLAY_BLOCK_UPDATE, DisplayUpdatePayload.CODEC);
	}

	/**
	 * Client-side only, send a display update packet to the server.
	 * @param blockEntity The display block entity.
	 */
	@Environment(EnvType.CLIENT)
	public static void sendDisplayUpdate(DisplayBlockEntity blockEntity) {
		if (blockEntity.getLevel() == null) {
			return;
		}
		TagValueOutput output = TagValueOutput.createWithContext(
				ProblemReporter.DISCARDING, blockEntity.getLevel().registryAccess());
		blockEntity.saveCustomOnly(output);
		ClientPlayNetworking.send(new DisplayUpdatePayload(blockEntity.getBlockPos(), output.buildResult()));
	}

	/**
	 * Server-side (integrated or dedicated) display packet receiver.
	 */
	public static void registerDisplayUpdateReceiver() {
		ServerPlayNetworking.registerGlobalReceiver(DISPLAY_BLOCK_UPDATE, (payload, context) -> {

			if (!DisplayBlock.canUse(context.player())) {
				return;
			}

			ServerLevel level = context.player().level();
			BlockPos pos = payload.pos();
			CompoundTag nbt = payload.nbt();

			// The handler already runs on the server thread, but stay explicit about it since the
			// packet carries a position that may not be loaded.
			context.server().executeIfPossible(() -> {
				if (level.getBlockEntity(pos) instanceof DisplayBlockEntity blockEntity) {
					blockEntity.loadCustomOnly(TagValueInput.create(
							ProblemReporter.DISCARDING, level.registryAccess(), nbt));
					blockEntity.setChanged();
					level.sendBlockUpdated(pos, blockEntity.getBlockState(), blockEntity.getBlockState(), Block.UPDATE_ALL);
				} else {
					WebStreamerMod.LOGGER.debug("Received a display update for a missing display block at {}", pos);
				}
			});

		});
	}

}
