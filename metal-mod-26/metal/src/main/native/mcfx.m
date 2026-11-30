// Render scale's upscale (mcopt.metal.RenderScale): MetalFX's spatial scaler stretches the world, drawn at a fraction of the
// window's resolution, onto the main color target before the GUI is drawn there at full size.
#import <Metal/Metal.h>
#import <MetalFX/MetalFX.h>
#include "mcmetal.h"

static id<MTLFXSpatialScaler> scaler;
static id<MTLTexture> scratch;  // the scaler's output when main's color can't be written by it directly (then blit-copied)
static NSUInteger inW, inH, outW, outH;
static MTLPixelFormat format;
static int state;  // 0 untried, 1 working, < 0 unsupported (the reason)

static void reset(void) {
	[scaler release];
	scaler = nil;
	[scratch release];
	scratch = nil;
}

// 1: encoded; <= 0: not done (the caller stretches with a blit): -1 no MetalFX on this device, -2 the scaler couldn't be made.
int mc_fx_upscale(Enc *enc, id<MTLTexture> src, id<MTLTexture> dst) {
	if (state < 0) return state;
	id<MTLDevice> device = enc->ctx->device;
	if (state == 0) {
		if (![MTLFXSpatialScalerDescriptor supportsDevice:device]) return state = -1;
		state = 1;
	}
	if (!scaler || src.width != inW || src.height != inH || dst.width != outW || dst.height != outH || dst.pixelFormat != format) {
		reset();
		@autoreleasepool {
			MTLFXSpatialScalerDescriptor *d = [[MTLFXSpatialScalerDescriptor new] autorelease];
			d.inputWidth = src.width;
			d.inputHeight = src.height;
			d.outputWidth = dst.width;
			d.outputHeight = dst.height;
			d.colorTextureFormat = src.pixelFormat;
			d.outputTextureFormat = dst.pixelFormat;
			d.colorProcessingMode = MTLFXSpatialScalerColorProcessingModePerceptual;  // gamma-encoded LDR, as the game draws it
			scaler = [d newSpatialScalerWithDevice:device];
			if (!scaler) return state = -2;
			MTLTextureUsage need = scaler.outputTextureUsage;
			if ((dst.usage & need) != need) {
				MTLTextureDescriptor *t = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:dst.pixelFormat width:dst.width
					height:dst.height mipmapped:NO];
				t.usage = need;
				t.storageMode = MTLStorageModePrivate;
				scratch = [device newTextureWithDescriptor:t];
			}
		}
		inW = src.width;
		inH = src.height;
		outW = dst.width;
		outH = dst.height;
		format = dst.pixelFormat;
	}
	scaler.colorTexture = src;
	scaler.outputTexture = scratch ? scratch : dst;
	scaler.inputContentWidth = src.width;
	scaler.inputContentHeight = src.height;
	[scaler encodeToCommandBuffer:mc_frame_cmd(enc)];
	if (scratch) [mc_blit(enc) copyFromTexture:scratch toTexture:dst];
	return 1;
}
