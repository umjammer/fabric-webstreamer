package fr.theorozier.webstreamer.display.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.texture.TextureHandle;
import org.bytedeco.javacv.Frame;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * <p>A GPU texture whose contents are replaced every time a new video frame is decoded.</p>
 *
 * <p>Frames arrive as tightly packed rows only by accident: FFmpeg pads each row to a 64 byte
 * boundary, so the row stride is copied one row at a time whenever it does not match the texture
 * width. The frames themselves are requested in RGBA so that the (SIMD accelerated) colour
 * conversion happens inside FFmpeg rather than in a Java loop.</p>
 *
 * <p>The texture manager only sees this object as a {@link TextureHandle}, registered through an
 * external texture provider: it resolves the current view each time a render type is prepared, so
 * reallocating on a resolution change is picked up without re-registering.</p>
 */
@Environment(EnvType.CLIENT)
public class DisplayTexture implements TextureHandle, AutoCloseable {

    /** Number of bytes per pixel of {@link GpuFormat#RGBA8_UNORM}. */
    private static final int PIXEL_SIZE = 4;

    private final String label;
    private final GpuSampler sampler;

    private GpuTexture texture;
    private GpuTextureView textureView;

    private int width = -1;
    private int height = -1;

    /** Scratch buffer used to repack padded frames, allocated lazily and grown on demand. */
    private ByteBuffer packBuffer;

    public DisplayTexture(String label) {
        this.label = label;
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        // Render types resolve the texture view every time they are prepared, and that throws if no
        // texture exists yet. A display is visible for a moment before its first frame is decoded,
        // so start out with a 1x1 placeholder rather than letting that window crash the frame.
        this.allocate(1, 1);
    }

    /** (Re)allocate the GPU texture, which can only be done for a fixed size. */
    private void allocate(int width, int height) {

        this.releaseTextures();

        GpuDevice device = RenderSystem.getDevice();
        this.texture = device.createTexture(this.label,
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        this.textureView = device.createTextureView(this.texture);

        this.width = width;
        this.height = height;

    }

    /** Close the GPU texture and its view, if any. */
    private void releaseTextures() {
        if (this.textureView != null) {
            this.textureView.close();
            this.textureView = null;
        }
        if (this.texture != null) {
            this.texture.close();
            this.texture = null;
        }
    }

    @Override
    public GpuTextureView textureView() {
        return this.textureView;
    }

    @Override
    public GpuSampler sampler() {
        return this.sampler;
    }

    /**
     * Upload tightly packable pixel data.
     *
     * @param data   The source pixels, RGBA8, starting at its current position.
     * @param width  Image width in pixels.
     * @param height Image height in pixels.
     * @param stride Distance in bytes between the start of two consecutive rows in {@code data}.
     */
    public void uploadRgba(ByteBuffer data, int width, int height, int stride) {

        RenderSystem.assertOnRenderThread();

        if (width <= 0 || height <= 0) {
            return;
        }

        if (this.texture == null || this.width != width || this.height != height) {
            this.allocate(width, height);
        }

        int rowBytes = width * PIXEL_SIZE;
        ByteBuffer source;

        if (stride == rowBytes && data.isDirect()) {
            source = data;
        } else {
            source = this.pack(data, rowBytes, height, stride);
        }

        RenderSystem.getDevice().createCommandEncoder()
                .writeToTexture(this.texture, source, 0, 0, 0, 0, width, height);

    }

    /** Copy {@code height} rows of {@code rowBytes} bytes into a tightly packed direct buffer. */
    private ByteBuffer pack(ByteBuffer data, int rowBytes, int height, int stride) {

        int required = rowBytes * height;
        if (this.packBuffer == null || this.packBuffer.capacity() < required) {
            if (this.packBuffer != null) {
                MemoryUtil.memFree(this.packBuffer);
            }
            this.packBuffer = MemoryUtil.memAlloc(required);
        }

        this.packBuffer.clear();

        int base = data.position();
        for (int row = 0; row < height; row++) {
            int offset = base + row * stride;
            this.packBuffer.put(data.slice(offset, rowBytes));
        }

        return this.packBuffer.flip();

    }

    /**
     * Upload a decoded video frame. Frames that are not 8 bit RGBA are ignored, which can only
     * happen if the grabber was not configured by {@link FrameGrabber}.
     */
    public void upload(Frame frame) {
        if (frame.imageDepth == Frame.DEPTH_UBYTE && frame.imageChannels == PIXEL_SIZE
                && frame.image[0] instanceof ByteBuffer data) {
            this.uploadRgba(data, frame.imageWidth, frame.imageHeight, frame.imageStride);
        }
    }

    @Override
    public void close() {
        this.releaseTextures();
        if (this.packBuffer != null) {
            MemoryUtil.memFree(this.packBuffer);
            this.packBuffer = null;
        }
        this.width = -1;
        this.height = -1;
    }

}
