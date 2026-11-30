package dev.dusk.metal;

import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;

final class MetalTexture extends GpuTexture {
	final long handle;
	private final MetalCommandEncoder encoder;
	private boolean closed;

	MetalTexture(MetalCommandEncoder encoder, long handle, int usage, String label, TextureFormat format, int width, int height, int layers, int mipLevels) {
		super(usage, label, format, width, height, layers, mipLevels);
		this.encoder = encoder;
		this.handle = handle;
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			this.encoder.releaseAfterGpu(this.handle);
		}
	}
}
