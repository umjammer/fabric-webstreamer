package fr.theorozier.webstreamer.display;

import fr.theorozier.webstreamer.WebStreamerMod;
import fr.theorozier.webstreamer.display.source.DisplaySource;
import fr.theorozier.webstreamer.display.source.NullDisplaySource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class DisplayBlockEntity extends BlockEntity {

    private DisplaySource source = NullDisplaySource.INSTANCE;
    private float width = 1;
    private float height = 1;
    private float audioDistance = 10f;
    private float audioVolume = 1f;

    public DisplayBlockEntity(BlockPos pos, BlockState state) {
        super(WebStreamerMod.DISPLAY_BLOCK_ENTITY, pos, state);
    }

    public void setSource(@NotNull DisplaySource source) {
        Objects.requireNonNull(source);
        this.source = source;
        this.markRenderDataSourceDirty();
        this.setChanged();
    }

    @NotNull
    public DisplaySource getSource() {
        return source;
    }

    /**
     * Reset the internal source URI, that is currently used with Twitch and YouTube sources in
     * order to reset the channels' cache. This also mark the render data as dirty in order to
     * update the URI on next render.
     */
    public void resetSourceUri() {
        this.source.resetUri();
        this.markRenderDataSourceDirty();
    }

    public void setSize(float width, float height) {
        this.width = width;
        this.height = height;
        this.setChanged();
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    public float calcWidthOffset() {
        return (this.width - 1) / -2f;
    }

    public float calcHeightOffset() {
        return (this.height - 1) / -2f;
    }

    public void setAudioConfig(float distance, float volume) {
        this.audioDistance = distance;
        this.audioVolume = volume;
        this.setChanged();
    }

    public float getAudioDistance() {
        return audioDistance;
    }

    public float getAudioVolume() {
        return audioVolume;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {

        super.saveAdditional(output);

        ValueOutput displayOutput = output.child("display");

        displayOutput.putFloat("width", this.width);
        displayOutput.putFloat("height", this.height);
        displayOutput.putFloat("audioDistance", this.audioDistance);
        displayOutput.putFloat("audioVolume", this.audioVolume);

        if (this.source != null) {
            displayOutput.putString("type", this.source.getType());
            this.source.write(displayOutput);
        } else {
            displayOutput.putString("type", "");
        }

    }

    @Override
    protected void loadAdditional(ValueInput input) {

        super.loadAdditional(input);

        input.child("display").ifPresent(displayInput -> {

            this.width = displayInput.getFloatOr("width", 1f);
            this.height = displayInput.getFloatOr("height", 1f);
            this.audioDistance = displayInput.getFloatOr("audioDistance", 10f);
            this.audioVolume = displayInput.getFloatOr("audioVolume", 1f);

            this.source = displayInput.getString("type")
                    .map(DisplaySource::newSourceFromType)
                    .orElse(NullDisplaySource.INSTANCE);
            this.source.read(displayInput);

            this.markRenderDataSourceDirty();

        });

    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }

    /** Utility method to make a log message prefixed by this display's position. */
    public String makeLog(String message) {
        return "[" + this.worldPosition.getX() + "/" + this.worldPosition.getY() + "/" + this.worldPosition.getZ() + "] " + message;
    }

    // Render data //

    private final Object cachedRenderDataGuard = new Object();
    private Object cachedRenderData;

    /**
     * <b>Should only be called from client side.</b>
     * @return A <code>DisplayRenderData</code> class, only valid on client side.
     */
    public Object getRenderData() {
        synchronized (this.cachedRenderDataGuard) {
            if (this.cachedRenderData == null) {
                this.cachedRenderData = new fr.theorozier.webstreamer.display.render.DisplayRenderData(this);
            }
            return this.cachedRenderData;
        }
    }

    /**
     * This internal method is used to mark internal render data URL as dirty.
     * This might be used from any side and is thread-safe.
     * This will actually do something only on the client-side and only if the
     * render data has been requested before.
     */
    private void markRenderDataSourceDirty() {
        synchronized (this.cachedRenderDataGuard) {
            if (this.cachedRenderData != null) {
                ((fr.theorozier.webstreamer.display.render.DisplayRenderData) this.cachedRenderData).markSourceDirty();
            }
        }
    }

}
