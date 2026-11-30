package dev.dusk.metal;

/** Metal could not be set up; the game falls back to OpenGL. */
public final class MetalInitException extends Exception {
	public MetalInitException(String message) {
		super(message);
	}
}
