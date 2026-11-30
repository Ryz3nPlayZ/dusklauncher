package mcopt.metal.pack;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * An Iris/OptiFine shader pack on disk: a zip or a folder holding a {@code shaders/} directory (at its root or one level down).
 * Paths given to {@link #read} are pack paths relative to that {@code shaders/} directory, with forward slashes.
 */
public final class PackSource implements AutoCloseable {
	private final FileSystem zip;
	private final Path root;
	private final String name;
	private final Map<String, Optional<String>> cache = new ConcurrentHashMap<>();

	private PackSource(FileSystem zip, Path root, String name) {
		this.zip = zip;
		this.root = root;
		this.name = name;
	}

	public static PackSource open(Path pack) throws IOException {
		String name = pack.getFileName().toString();
		if (Files.isDirectory(pack)) return new PackSource(null, findShaders(pack, name), name);
		FileSystem fs = FileSystems.newFileSystem(pack);
		try {
			return new PackSource(fs, findShaders(fs.getPath("/"), name), name);
		} catch (IOException | RuntimeException e) {
			fs.close();
			throw e;
		}
	}

	private static Path findShaders(Path base, String name) throws IOException {
		Path direct = base.resolve("shaders");
		if (Files.isDirectory(direct)) return direct;
		try (Stream<Path> children = Files.list(base)) {
			for (Path child : children.toList()) {
				Path nested = child.resolve("shaders");
				if (Files.isDirectory(child) && Files.isDirectory(nested)) return nested;
			}
		}
		throw new IOException(name + " has no shaders/ folder, so it isn't an Iris or OptiFine shader pack");
	}

	public String name() {
		return this.name;
	}

	/** Normalizes a pack path: forward slashes, no leading slash, "." and ".." resolved. */
	public static String normalize(String path) {
		List<String> parts = new ArrayList<>();
		for (String p : path.replace('\\', '/').split("/")) {
			if (p.isEmpty() || p.equals(".")) continue;
			if (p.equals("..")) {
				if (!parts.isEmpty()) parts.remove(parts.size() - 1);
			} else {
				parts.add(p);
			}
		}
		return String.join("/", parts);
	}

	/** The file's text, or empty when the pack has no such file. */
	public Optional<String> read(String path) {
		return this.cache.computeIfAbsent(normalize(path), p -> {
			Path file = this.root.resolve(p);
			if (!Files.isRegularFile(file)) return Optional.empty();
			try {
				return Optional.of(new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n'));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	public boolean exists(String path) {
		return Files.isRegularFile(this.root.resolve(normalize(path)));
	}

	/** File names (not paths) directly inside a pack folder ("" for the shaders/ folder itself). */
	public TreeSet<String> list(String folder) {
		TreeSet<String> out = new TreeSet<>();
		Path dir = folder.isEmpty() ? this.root : this.root.resolve(normalize(folder));
		if (!Files.isDirectory(dir)) return out;
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(Files::isRegularFile).forEach(f -> out.add(f.getFileName().toString()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out;
	}

	/** Every file in the pack, as pack paths. */
	public List<String> walk() {
		try (Stream<Path> s = Files.walk(this.root)) {
			return s.filter(Files::isRegularFile).map(f -> normalize(this.root.relativize(f).toString())).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Sub-folders directly inside the shaders/ folder. */
	public TreeSet<String> folders() {
		TreeSet<String> out = new TreeSet<>();
		try (Stream<Path> s = Files.list(this.root)) {
			s.filter(Files::isDirectory).forEach(f -> {
				String n = f.getFileName().toString();
				out.add(n.endsWith("/") ? n.substring(0, n.length() - 1) : n);
			});
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out;
	}

	@Override
	public void close() throws IOException {
		if (this.zip != null) this.zip.close();
	}
}
