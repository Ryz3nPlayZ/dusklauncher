package mcopt.metal.pack;

/** A shader pack problem worth showing the player: a missing file, a compile error, something Metal can't do. */
public final class PackException extends RuntimeException {
	public PackException(String message) {
		super(message);
	}

	public PackException(String message, Throwable cause) {
		super(message, cause);
	}
}
