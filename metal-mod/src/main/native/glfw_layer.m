// DuskMetal: puts a CAMetalLayer behind a GLFW window that was created with GLFW_NO_API, so the backend can present
// into it. GLFW 3.3/3.4 leave the content view layer-less in that mode.
#import <AppKit/AppKit.h>
#import <QuartzCore/CAMetalLayer.h>

#include "mine2metal.h"

int64_t m2m_glfw_attach_layer(int64_t ns_window) {
	@autoreleasepool {
		NSWindow *window = (__bridge NSWindow *)(void *)(intptr_t)ns_window;
		NSView *view = window.contentView;
		CAMetalLayer *layer = [CAMetalLayer layer];
		[view setWantsLayer:YES];
		[view setLayer:layer];
		layer.contentsScale = window.backingScaleFactor;
		return (int64_t)(intptr_t)CFBridgingRetain(layer);
	}
}

double m2m_glfw_backing_scale(int64_t ns_window) {
	NSWindow *window = (__bridge NSWindow *)(void *)(intptr_t)ns_window;
	return window.backingScaleFactor;
}
