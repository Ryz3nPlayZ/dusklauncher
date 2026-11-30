package mcopt.metal.pack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pack's options with their default values, from the {@code #define}s in its shader sources (first definition wins).
 * {@code #define NAME value} is a value option; {@code #define NAME} is a boolean that is on, and {@code //#define NAME} one that is
 * off. Plain constants come along too, which is harmless for evaluating .properties files; the options screen will need Iris's
 * stricter rules.
 */
public final class PackOptions {
	private static final Pattern VALUE = Pattern.compile("^\\s*#\\s*define\\s+(\\w+)\\s+([^/\\s][^/]*?)\\s*(//.*)?$");
	private static final Pattern BOOL = Pattern.compile("^\\s*(//\\s*)?#\\s*define\\s+(\\w+)\\s*(//.*)?$");

	/** Option name to default value; booleans are "" when on, null when off. */
	public final Map<String, String> defaults = new LinkedHashMap<>();

	private PackOptions() {
	}

	public static PackOptions scan(PackSource pack) {
		PackOptions o = new PackOptions();
		for (String path : pack.walk()) {
			if (!path.matches(".*\\.(glsl|vsh|fsh|csh|gsh|inc)$")) continue;
			for (String line : pack.read(path).orElse("").split("\n")) {
				if (!line.contains("define")) continue;
				Matcher v = VALUE.matcher(line);
				if (v.matches()) {
					o.defaults.putIfAbsent(v.group(1), v.group(2).trim());
					continue;
				}
				Matcher b = BOOL.matcher(line);
				if (b.matches()) o.defaults.putIfAbsent(b.group(2), b.group(1) == null ? "" : null);
			}
		}
		return o;
	}

	/** {@code base} plus every option that is defined, for evaluating shaders.properties. */
	public Map<String, String> macros(Map<String, String> base) {
		Map<String, String> out = new LinkedHashMap<>(base);
		for (Map.Entry<String, String> e : this.defaults.entrySet()) if (e.getValue() != null) out.putIfAbsent(e.getKey(), e.getValue());
		return out;
	}
}
