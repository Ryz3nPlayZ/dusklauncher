package mcopt.metal.pack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything that has to happen to a pack program's source before the GLSL preprocessor sees it: inlining {@code #include}s
 * (Iris style: "/lib/x.glsl" is from the shaders/ folder, "x.glsl" from the including file's folder), turning Iris's comment
 * directives (DRAWBUFFERS, RENDERTARGETS, and {@code const} settings written inside comments) into {@code #pragma dusk} lines so
 * they survive preprocessing and are only seen when their branch is active, dropping the pack's {@code #version} and
 * {@code #extension} lines, and prepending our own {@code #version 460} and the standard macros.
 */
public final class PackPreprocessor {
	private static final Pattern INCLUDE = Pattern.compile("^\\s*#\\s*include\\s+[\"<]([^\">]+)[\">].*$");
	private static final Pattern VERSION = Pattern.compile("^\\s*#\\s*version\\s+(\\d+)\\s*(\\w*).*$");
	private static final Pattern EXTENSION = Pattern.compile("^\\s*#\\s*extension\\b.*$");
	private static final Pattern DRAWBUFFERS = Pattern.compile("DRAWBUFFERS\\s*:\\s*([0-9A-Fa-f]+)");
	private static final Pattern RENDERTARGETS = Pattern.compile("RENDERTARGETS\\s*:\\s*([0-9]+(?:\\s*,\\s*[0-9]+)*)");
	private static final Pattern CONST = Pattern.compile("\\bconst\\s+(\\w+)\\s+(\\w+)\\s*=\\s*([^;]+);");
	private static final int MAX_DEPTH = 48;

	public record Prepared(String text, int declaredVersion, String declaredProfile) {
	}

	private PackPreprocessor() {
	}

	public static Prepared prepare(PackSource pack, String path, Map<String, String> macros) {
		StringBuilder body = new StringBuilder();
		expand(pack, PackSource.normalize(path), body, new ArrayDeque<>());
		int version = 110;
		String profile = "";
		StringBuilder out = new StringBuilder(body.length() + 4096);
		out.append("#version 460\n");
		for (Map.Entry<String, String> m : macros.entrySet()) {
			out.append("#define ").append(m.getKey());
			if (!m.getValue().isEmpty()) out.append(' ').append(m.getValue());
			out.append('\n');
		}
		boolean seenVersion = false;
		for (String line : body.toString().split("\n", -1)) {
			Matcher v = VERSION.matcher(line);
			if (v.matches()) {
				if (!seenVersion) {
					seenVersion = true;
					version = Integer.parseInt(v.group(1));
					profile = v.group(2);
				}
				out.append('\n');
			} else if (EXTENSION.matcher(line).matches()) {
				out.append('\n');
			} else {
				out.append(line).append('\n');
			}
		}
		return new Prepared(out.toString(), version, profile);
	}

	private static void expand(PackSource pack, String path, StringBuilder out, Deque<String> stack) {
		if (stack.contains(path)) throw new PackException("#include cycle: " + String.join(" -> ", stack) + " -> " + path);
		if (stack.size() > MAX_DEPTH) throw new PackException("#include nesting deeper than " + MAX_DEPTH + " at " + path);
		String text = pack.read(path).orElseThrow(() -> new PackException("missing file " + path
			+ (stack.isEmpty() ? "" : " (included from " + stack.peek() + ")")));
		stack.push(path);
		String dir = path.contains("/") ? path.substring(0, path.lastIndexOf('/') + 1) : "";
		for (String line : stripComments(text).split("\n", -1)) {
			Matcher m = INCLUDE.matcher(line);
			if (m.matches()) {
				String target = m.group(1);
				String resolved = target.startsWith("/") ? PackSource.normalize(target) : PackSource.normalize(dir + target);
				expand(pack, resolved, out, stack);
				out.append('\n');
			} else {
				out.append(line).append('\n');
			}
		}
		stack.pop();
	}

	/**
	 * Removes comments (keeping line breaks so line counts survive) except that Iris directives written inside block comments become
	 * {@code #pragma dusk ...} lines in their place.
	 */
	static String stripComments(String s) {
		StringBuilder out = new StringBuilder(s.length());
		int n = s.length();
		for (int i = 0; i < n; i++) {
			char c = s.charAt(i);
			if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
				int end = s.indexOf('\n', i);
				if (end < 0) end = n;
				// a line comment ending in a backslash continues onto the next line
				while (end > 0 && end < n && s.charAt(end - 1) == '\\') {
					int next = s.indexOf('\n', end + 1);
					out.append('\n');
					end = next < 0 ? n : next;
				}
				i = end - 1;
			} else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
				int end = s.indexOf("*/", i + 2);
				if (end < 0) end = n;
				String body = s.substring(i + 2, Math.min(end, n));
				String directives = directives(body);
				if (!directives.isEmpty()) out.append('\n').append(directives);
				int lines = 0;
				for (int k = 0; k < body.length(); k++) if (body.charAt(k) == '\n') lines++;
				if (directives.isEmpty()) out.append(' ');
				for (int k = directives.isEmpty() ? 0 : 1; k < lines; k++) out.append('\n');
				if (!directives.isEmpty()) out.append('\n');
				i = Math.min(end + 1, n);
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

	private static String directives(String comment) {
		StringBuilder d = new StringBuilder();
		Matcher m = DRAWBUFFERS.matcher(comment);
		// "_" keeps the GLSL preprocessor from reading a value like 03648 as a bad octal number
		if (m.find()) d.append("#pragma dusk DRAWBUFFERS _").append(m.group(1)).append('\n');
		m = RENDERTARGETS.matcher(comment);
		if (m.find()) d.append("#pragma dusk RENDERTARGETS ").append(m.group(1).replaceAll("\\s", "")).append('\n');
		m = CONST.matcher(comment);
		while (m.find()) {
			d.append("#pragma dusk CONST ").append(m.group(1)).append(' ').append(m.group(2)).append(' ')
				.append(m.group(3).trim().replaceAll("\\s+", " ")).append('\n');
		}
		return d.toString();
	}
}
