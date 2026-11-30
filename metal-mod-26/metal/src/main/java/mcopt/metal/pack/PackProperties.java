package mcopt.metal.pack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A pack .properties file (shaders.properties, block.properties...) read the way Iris reads it: run through a C-style preprocessor
 * ({@code #if}, {@code #ifdef}, {@code #elif}, {@code #else}, {@code #endif}, {@code #define}, {@code #undef}) with the standard
 * macros and the option values, then parsed as key=value lines. Any other line starting with {@code #} is a comment.
 */
public final class PackProperties {
	public final Map<String, String> values = new LinkedHashMap<>();
	private final Map<String, String> macros;

	private PackProperties(Map<String, String> macros) {
		this.macros = new LinkedHashMap<>(macros);
	}

	public static PackProperties read(PackSource pack, String path, Map<String, String> macros) {
		PackProperties p = new PackProperties(macros);
		pack.read(path).ifPresent(p::parse);
		return p;
	}

	public String get(String key) {
		return this.values.get(key);
	}

	/**
	 * Whether {@code program.<program>.enabled} leaves the program on. The value is true, false, or an option expression such as
	 * {@code COLORED_LIGHTING} or {@code !SHADOWS}.
	 */
	public boolean programEnabled(String program) {
		String v = this.values.get("program." + program + ".enabled");
		if (v == null) return true;
		v = v.trim();
		if (v.equalsIgnoreCase("true")) return true;
		if (v.equalsIgnoreCase("false")) return false;
		return truthy(v);
	}

	/** Evaluates a preprocessor-style expression against this file's macros (undefined names are 0, empty-defined names are 1). */
	public boolean truthy(String expr) {
		return new Expr(expr, this.macros, 0).parse() != 0;
	}

	private void parse(String text) {
		Deque<boolean[]> stack = new ArrayDeque<>(); // {this branch active, some branch already taken, parent active}
		StringBuilder logical = new StringBuilder();
		List<String> lines = new ArrayList<>();
		for (String raw : text.split("\n", -1)) {
			if (raw.endsWith("\\") && !raw.trim().startsWith("#")) {
				logical.append(raw, 0, raw.length() - 1);
				continue;
			}
			logical.append(raw);
			lines.add(logical.toString());
			logical.setLength(0);
		}
		if (logical.length() > 0) lines.add(logical.toString());
		for (String line : lines) {
			String t = line.trim();
			boolean active = stack.isEmpty() || stack.peek()[0];
			if (t.startsWith("#")) {
				String d = t.substring(1).trim();
				String word = d.split("\\s+", 2)[0];
				String rest = d.length() > word.length() ? d.substring(word.length()).trim() : "";
				switch (word) {
					case "if" -> {
						boolean on = active && truthy(rest);
						stack.push(new boolean[] {on, on, active});
					}
					case "ifdef", "ifndef" -> {
						boolean def = this.macros.containsKey(rest.split("\\s+")[0]);
						boolean on = active && (word.equals("ifdef") == def);
						stack.push(new boolean[] {on, on, active});
					}
					case "elif" -> {
						if (stack.isEmpty()) continue;
						boolean[] top = stack.peek();
						boolean on = top[2] && !top[1] && truthy(rest);
						top[0] = on;
						top[1] |= on;
					}
					case "else" -> {
						if (stack.isEmpty()) continue;
						boolean[] top = stack.peek();
						top[0] = top[2] && !top[1];
						top[1] = true;
					}
					case "endif" -> {
						if (!stack.isEmpty()) stack.pop();
					}
					case "define" -> {
						if (!active || rest.isEmpty()) continue;
						String[] kv = rest.split("\\s+", 2);
						this.macros.put(kv[0], kv.length > 1 ? kv[1].trim() : "");
					}
					case "undef" -> {
						if (active) this.macros.remove(rest);
					}
					default -> {
						// a comment
					}
				}
				continue;
			}
			if (!active || t.isEmpty() || t.startsWith("!")) continue;
			int eq = -1;
			for (int i = 0; i < t.length(); i++) {
				char c = t.charAt(i);
				if (c == '=' || c == ':') {
					eq = i;
					break;
				}
			}
			if (eq < 0) continue;
			this.values.put(t.substring(0, eq).trim(), t.substring(eq + 1).trim());
		}
	}

	/** A small recursive-descent evaluator for #if expressions (C precedence, integer and float values). */
	private static final class Expr {
		private final String s;
		private final Map<String, String> macros;
		private final int depth;
		private int i;

		Expr(String s, Map<String, String> macros, int depth) {
			this.s = s;
			this.macros = macros;
			this.depth = depth;
		}

		double parse() {
			if (this.depth > 16) return 0;
			double v = or();
			return v;
		}

		private double or() {
			double v = and();
			while (eat("||")) {
				double r = and();
				v = (v != 0 || r != 0) ? 1 : 0;
			}
			return v;
		}

		private double and() {
			double v = equality();
			while (eat("&&")) {
				double r = equality();
				v = (v != 0 && r != 0) ? 1 : 0;
			}
			return v;
		}

		private double equality() {
			double v = relational();
			while (true) {
				if (eat("==")) v = v == relational() ? 1 : 0;
				else if (eat("!=")) v = v != relational() ? 1 : 0;
				else return v;
			}
		}

		private double relational() {
			double v = additive();
			while (true) {
				if (eat("<=")) v = v <= additive() ? 1 : 0;
				else if (eat(">=")) v = v >= additive() ? 1 : 0;
				else if (peek('<') && !peekAt(1, '<')) {
					this.i++;
					v = v < additive() ? 1 : 0;
				} else if (peek('>') && !peekAt(1, '>')) {
					this.i++;
					v = v > additive() ? 1 : 0;
				} else return v;
			}
		}

		private double additive() {
			double v = multiplicative();
			while (true) {
				if (peek('+')) {
					this.i++;
					v += multiplicative();
				} else if (peek('-')) {
					this.i++;
					v -= multiplicative();
				} else return v;
			}
		}

		private double multiplicative() {
			double v = unary();
			while (true) {
				if (peek('*')) {
					this.i++;
					v *= unary();
				} else if (peek('/')) {
					this.i++;
					double r = unary();
					v = r == 0 ? 0 : v / r;
				} else if (peek('%')) {
					this.i++;
					double r = unary();
					v = r == 0 ? 0 : v % r;
				} else return v;
			}
		}

		private double unary() {
			skip();
			if (peek('!') && !peekAt(1, '=')) {
				this.i++;
				return unary() == 0 ? 1 : 0;
			}
			if (peek('-')) {
				this.i++;
				return -unary();
			}
			if (peek('+')) {
				this.i++;
				return unary();
			}
			return primary();
		}

		private double primary() {
			skip();
			if (this.i >= this.s.length()) return 0;
			char c = this.s.charAt(this.i);
			if (c == '(') {
				this.i++;
				double v = or();
				eat(")");
				return v;
			}
			if (Character.isDigit(c) || c == '.') {
				int start = this.i;
				while (this.i < this.s.length() && (Character.isLetterOrDigit(this.s.charAt(this.i)) || this.s.charAt(this.i) == '.')) this.i++;
				return number(this.s.substring(start, this.i));
			}
			if (Character.isLetter(c) || c == '_') {
				int start = this.i;
				while (this.i < this.s.length() && (Character.isLetterOrDigit(this.s.charAt(this.i)) || this.s.charAt(this.i) == '_')) this.i++;
				String name = this.s.substring(start, this.i);
				if (name.equals("defined")) {
					skip();
					boolean paren = eat("(");
					skip();
					int ns = this.i;
					while (this.i < this.s.length() && (Character.isLetterOrDigit(this.s.charAt(this.i)) || this.s.charAt(this.i) == '_')) this.i++;
					String target = this.s.substring(ns, this.i);
					if (paren) eat(")");
					return this.macros.containsKey(target) ? 1 : 0;
				}
				if (name.equals("true")) return 1;
				if (name.equals("false")) return 0;
				String value = this.macros.get(name);
				if (value == null) return 0;
				if (value.isEmpty()) return 1;
				return new Expr(value, this.macros, this.depth + 1).parse();
			}
			this.i++; // unknown character: skip it
			return 0;
		}

		private static double number(String t) {
			String n = t.replaceAll("[uUlLfF]+$", "");
			try {
				if (n.startsWith("0x") || n.startsWith("0X")) return Long.parseLong(n.substring(2), 16);
				return Double.parseDouble(n);
			} catch (NumberFormatException e) {
				return 0;
			}
		}

		private void skip() {
			while (this.i < this.s.length() && Character.isWhitespace(this.s.charAt(this.i))) this.i++;
		}

		private boolean peek(char c) {
			skip();
			return this.i < this.s.length() && this.s.charAt(this.i) == c;
		}

		private boolean peekAt(int off, char c) {
			return this.i + off < this.s.length() && this.s.charAt(this.i + off) == c;
		}

		private boolean eat(String tok) {
			skip();
			if (this.s.startsWith(tok, this.i)) {
				this.i += tok.length();
				return true;
			}
			return false;
		}
	}
}
