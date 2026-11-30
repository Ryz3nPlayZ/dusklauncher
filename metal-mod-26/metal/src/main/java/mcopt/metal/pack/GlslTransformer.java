package mcopt.metal.pack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Rewrites preprocessed pack GLSL (any version, compatibility-profile builtins included) into Vulkan-flavoured GLSL 460 that
 * shaderc can compile and SPIRV-Cross can turn into Metal, the way Iris's transformer turns it into core-profile GLSL:
 * <ul>
 * <li>{@code attribute}/{@code varying} become {@code in}/{@code out}, and every varying gets an explicit location shared by name
 * with the other stage ({@link #link}), since Metal matches stage outputs to inputs by location</li>
 * <li>fixed-function builtins (gl_Vertex, gl_Color, gl_MultiTexCoordN, gl_Normal, gl_ModelViewMatrix, ftransform(), gl_FragData,
 * gl_FragColor, gl_TexCoord, gl_FrontColor, gl_Fog...) become the iris_* inputs and uniforms the renderer feeds</li>
 * <li>removed texture functions (texture2D, shadow2D, texture2DLod...) become their modern forms; a sampler called
 * {@code texture} becomes {@code gtexture}, as in Iris</li>
 * <li>uniform initializers are dropped (Vulkan GLSL has none; the renderer supplies defaults)</li>
 * </ul>
 * Comment directives arrive as {@code #pragma dusk ...} lines (see {@link PackPreprocessor}) and are collected here.
 */
public final class GlslTransformer {
	public enum Stage {
		VERTEX("vsh"), GEOMETRY("gsh"), FRAGMENT("fsh"), COMPUTE("csh");

		public final String extension;

		Stage(String extension) {
			this.extension = extension;
		}
	}

	/** A stage interface variable as declared by the pack, after builtin rewriting. */
	public record Varying(String name, String type, String interpolation, String array, int explicitLocation) {
		int slots() {
			int per = switch (this.type) {
				case "mat2", "mat2x2", "mat2x3", "mat2x4", "dvec3", "dvec4" -> 2;
				case "mat3", "mat3x2", "mat3x3", "mat3x4" -> 3;
				case "mat4", "mat4x2", "mat4x3", "mat4x4" -> 4;
				default -> 1;
			};
			if (this.array.isEmpty()) return per;
			String inner = this.array.substring(1, this.array.length() - 1).trim();
			try {
				return per * Integer.parseInt(inner);
			} catch (NumberFormatException e) {
				throw new PackException("varying " + this.name + this.array + " needs a constant array size");
			}
		}
	}

	/** Vertex input locations by name: the renderer's vertex descriptors use these. */
	public static final Map<String, Integer> ATTRIBUTE_LOCATIONS = Map.ofEntries(
		Map.entry("iris_Position", 0), Map.entry("iris_Color", 1), Map.entry("iris_UV0", 2), Map.entry("iris_UV1", 3),
		Map.entry("iris_UV2", 4), Map.entry("iris_Normal", 5), Map.entry("mc_Entity", 10), Map.entry("mc_midTexCoord", 11),
		Map.entry("at_tangent", 12), Map.entry("at_midBlock", 13), Map.entry("at_velocity", 14));
	private static final Map<String, String> ATTRIBUTE_TYPES = Map.of("iris_Position", "vec3", "iris_Color", "vec4",
		"iris_UV0", "vec2", "iris_UV1", "ivec2", "iris_UV2", "ivec2", "iris_Normal", "vec3");
	/** Iris core-profile attribute names, folded into the iris_* ones so a pack can't declare the same input twice. */
	private static final Map<String, String> CORE_ATTRIBUTES = Map.of("vaPosition", "iris_Position", "vaColor", "iris_Color",
		"vaUV0", "iris_UV0", "vaUV1", "iris_UV1", "vaUV2", "iris_UV2", "vaNormal", "iris_Normal");

	/** Iris core-profile uniform names, folded into the iris_* ones (packs use them with or without declaring them). */
	private static final Map<String, String> CORE_UNIFORMS = Map.of("modelViewMatrix", "iris_ModelViewMat", "projectionMatrix",
		"iris_ProjMat", "normalMatrix", "iris_NormalMat", "textureMatrix", "iris_TextureMat", "modelViewMatrixInverse",
		"iris_ModelViewMatInverse", "projectionMatrixInverse", "iris_ProjMatInverse", "chunkOffset", "iris_ChunkOffset");

	private static final Map<String, String> UNIFORM_TYPES = Map.ofEntries(Map.entry("iris_ModelViewMat", "mat4"),
		Map.entry("iris_ProjMat", "mat4"), Map.entry("iris_NormalMat", "mat3"), Map.entry("iris_TextureMat", "mat4"),
		Map.entry("iris_LightmapTextureMatrix", "mat4"), Map.entry("iris_ModelViewMatInverse", "mat4"),
		Map.entry("iris_ProjMatInverse", "mat4"), Map.entry("iris_ChunkOffset", "vec3"), Map.entry("iris_Fog", "iris_FogParameters"));

	private static final Map<String, String> RENAMES = Map.ofEntries(Map.entry("texture2D", "texture"),
		Map.entry("texture3D", "texture"), Map.entry("textureCube", "texture"), Map.entry("texture1D", "texture"),
		Map.entry("texture2DLod", "textureLod"), Map.entry("texture2DLodEXT", "textureLod"), Map.entry("texture2DLodARB", "textureLod"),
		Map.entry("texture3DLod", "textureLod"), Map.entry("textureCubeLod", "textureLod"), Map.entry("texture2DGrad", "textureGrad"),
		Map.entry("texture2DGradARB", "textureGrad"), Map.entry("texture2DGradEXT", "textureGrad"),
		Map.entry("texture3DGrad", "textureGrad"), Map.entry("texture2DProj", "textureProj"),
		Map.entry("texture2DProjLod", "textureProjLod"), Map.entry("texelFetch2D", "texelFetch"),
		Map.entry("texelFetch3D", "texelFetch"), Map.entry("textureSize2D", "textureSize"));
	private static final Map<String, String> SHADOW_RENAMES = Map.of("shadow2D", "texture", "shadow2DLod", "textureLod",
		"shadow2DProj", "textureProj", "shadow2DProjLod", "textureProjLod", "shadow2DGrad", "textureGrad");

	private static final Set<String> INTERPOLATION = Set.of("flat", "smooth", "noperspective", "centroid", "sample", "invariant", "precise");
	private static final Set<String> PRECISION = Set.of("highp", "mediump", "lowp");
	private static final Set<String> STORAGE = Set.of("attribute", "varying", "in", "out", "uniform", "buffer", "shared", "const");

	/** One stage, parsed and rewritten, waiting for {@link #link} to give its varyings locations. */
	public static final class Parsed {
		public final Stage stage;
		public final List<String> pragmas = new ArrayList<>();
		public final Map<String, Varying> ins = new LinkedHashMap<>();
		public final Map<String, Varying> outs = new LinkedHashMap<>();
		public final List<String> warnings = new ArrayList<>();
		final Set<String> builtinInputs = new TreeSet<>();
		final Set<String> builtinUniforms = new TreeSet<>();
		final Set<Integer> fragData = new TreeSet<>();
		final List<Stmt> stmts = new ArrayList<>();

		Parsed(Stage stage) {
			this.stage = stage;
		}
	}

	private static final class Tok {
		static final int WS = 0, IDENT = 1, NUM = 2, PUNCT = 3;
		final String s;
		final int kind;

		Tok(String s, int kind) {
			this.s = s;
			this.kind = kind;
		}

		boolean is(String text) {
			return this.s.equals(text);
		}

		@Override
		public String toString() {
			return this.s;
		}
	}

	private record Declarator(String name, String array, String init) {
	}

	private static final class Decl {
		String layout = "";
		int location = -1;
		String storage;
		final List<String> qualifiers = new ArrayList<>();
		String type;
		final List<Declarator> declarators = new ArrayList<>();
	}

	private static final class Stmt {
		final List<Tok> toks;
		Decl decl;
		/** Replacement text for the whole statement, set while emitting. */
		String replacement;

		Stmt(List<Tok> toks) {
			this.toks = toks;
		}
	}

	private GlslTransformer() {
	}

	// ---------------------------------------------------------------- parse

	public static Parsed parse(String preprocessed, Stage stage, int declaredVersion) {
		Parsed p = new Parsed(stage);
		StringBuilder body = new StringBuilder(preprocessed.length());
		for (String line : preprocessed.split("\n", -1)) {
			String t = line.trim();
			if (t.startsWith("#")) {
				String d = t.substring(1).trim();
				if (d.startsWith("pragma")) {
					String rest = d.substring(6).trim();
					if (rest.startsWith("dusk ")) p.pragmas.add(rest.substring(5).trim());
				}
				body.append('\n');
				continue;
			}
			body.append(line).append('\n');
		}
		List<Tok> toks = tokenize(body.toString());
		toks = renameReserved(toks, declaredVersion);
		toks = renameSamplerTexture(toks);
		toks = rewriteBuiltins(toks, p);
		toks = renameFunctions(toks);
		splitStatements(toks, p);
		for (Stmt s : p.stmts) {
			s.decl = parseDecl(s.toks);
			if (s.decl != null) collect(s, p);
		}
		return p;
	}

	private static List<Tok> tokenize(String s) {
		List<Tok> out = new ArrayList<>(s.length() / 3);
		int n = s.length();
		int i = 0;
		while (i < n) {
			char c = s.charAt(i);
			int start = i;
			if (Character.isWhitespace(c)) {
				while (i < n && Character.isWhitespace(s.charAt(i))) i++;
				out.add(new Tok(s.substring(start, i), Tok.WS));
			} else if (Character.isLetter(c) || c == '_') {
				while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) i++;
				out.add(new Tok(s.substring(start, i), Tok.IDENT));
			} else if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(s.charAt(i + 1)))) {
				while (i < n) {
					char d = s.charAt(i);
					if (Character.isLetterOrDigit(d) || d == '.' || d == '_') {
						i++;
					} else if ((d == '+' || d == '-') && (s.charAt(i - 1) == 'e' || s.charAt(i - 1) == 'E')
						&& !s.substring(start, i).startsWith("0x")) {
						i++;
					} else {
						break;
					}
				}
				out.add(new Tok(s.substring(start, i), Tok.NUM));
			} else {
				out.add(new Tok(String.valueOf(c), Tok.PUNCT));
				i++;
			}
		}
		return out;
	}

	private static int nextSig(List<Tok> t, int i) {
		while (i < t.size() && t.get(i).kind == Tok.WS) i++;
		return i;
	}

	private static int prevSig(List<Tok> t, int i) {
		while (i >= 0 && t.get(i).kind == Tok.WS) i--;
		return i;
	}

	/** Index of the bracket closing the one at {@code open}. */
	private static int match(List<Tok> t, int open) {
		String o = t.get(open).s;
		String c = o.equals("(") ? ")" : o.equals("[") ? "]" : "}";
		int depth = 0;
		for (int i = open; i < t.size(); i++) {
			if (t.get(i).is(o)) depth++;
			else if (t.get(i).is(c) && --depth == 0) return i;
		}
		throw new PackException("unbalanced " + o);
	}

	private static boolean isMember(List<Tok> t, int i) {
		int p = prevSig(t, i - 1);
		return p >= 0 && t.get(p).is(".");
	}

	/** Words that became keywords after the pack's GLSL version and so can't be names any more. */
	private static List<Tok> renameReserved(List<Tok> t, int version) {
		Set<String> words = new LinkedHashSet<>();
		if (version < 400) words.addAll(List.of("sample", "patch", "subroutine", "precise"));
		if (version < 430) words.addAll(List.of("buffer", "shared"));
		if (words.isEmpty()) return t;
		List<Tok> out = new ArrayList<>(t.size());
		for (Tok k : t) out.add(k.kind == Tok.IDENT && words.contains(k.s) ? new Tok("dusk_" + k.s, Tok.IDENT) : k);
		return out;
	}

	/** Iris renames a sampler called {@code texture} (legal in old GLSL, a builtin function now) to {@code gtexture}. */
	private static List<Tok> renameSamplerTexture(List<Tok> t) {
		List<Tok> out = new ArrayList<>(t.size());
		for (int i = 0; i < t.size(); i++) {
			Tok k = t.get(i);
			if (k.kind == Tok.IDENT && k.is("texture") && !isMember(t, i)) {
				int n = nextSig(t, i + 1);
				if (n >= t.size() || !t.get(n).is("(")) {
					out.add(new Tok("gtexture", Tok.IDENT));
					continue;
				}
			}
			out.add(k);
		}
		return out;
	}

	private static List<Tok> renameFunctions(List<Tok> t) {
		List<Tok> out = new ArrayList<>(t.size());
		List<Integer> closeAfter = new ArrayList<>();
		for (int i = 0; i < t.size(); i++) {
			Tok k = t.get(i);
			if (k.kind == Tok.IDENT && !isMember(t, i)) {
				String r = RENAMES.get(k.s);
				if (r != null) {
					out.add(new Tok(r, Tok.IDENT));
					continue;
				}
				String shadow = SHADOW_RENAMES.get(k.s);
				if (shadow != null) {
					int open = nextSig(t, i + 1);
					if (open < t.size() && t.get(open).is("(")) {
						// shadow2D returned a vec4; texture() on a shadow sampler returns a float
						out.add(new Tok("vec4", Tok.IDENT));
						out.add(new Tok("(", Tok.PUNCT));
						out.add(new Tok(shadow, Tok.IDENT));
						closeAfter.add(match(t, open));
						continue;
					}
				}
			}
			out.add(k);
			while (closeAfter.contains(i)) {
				closeAfter.remove((Integer) i);
				out.add(new Tok(")", Tok.PUNCT));
			}
		}
		return out;
	}

	private static void emitText(List<Tok> out, String text) {
		out.addAll(tokenize(text));
	}

	private static List<Tok> rewriteBuiltins(List<Tok> t, Parsed p) {
		boolean vs = p.stage == Stage.VERTEX;
		boolean fs = p.stage == Stage.FRAGMENT;
		List<Tok> out = new ArrayList<>(t.size());
		Set<String> ownCore = ownCoreUniformNames(t);
		for (int i = 0; i < t.size(); i++) {
			Tok k = t.get(i);
			if (k.kind != Tok.IDENT || isMember(t, i)) {
				out.add(k);
				continue;
			}
			String coreUniform = CORE_UNIFORMS.get(k.s);
			if (coreUniform != null && !ownCore.contains(k.s)) {
				uniform(out, p, coreUniform);
				continue;
			}
			String core = CORE_ATTRIBUTES.get(k.s);
			if (vs && core != null) {
				p.builtinInputs.add(core);
				out.add(new Tok(core, Tok.IDENT));
				continue;
			}
			switch (k.s) {
				case "gl_Vertex" -> {
					if (!vs) throw new PackException("gl_Vertex outside a vertex shader");
					p.builtinInputs.add("iris_Position");
					p.builtinUniforms.add("iris_ChunkOffset");
					emitText(out, "vec4(iris_Position + iris_ChunkOffset, 1.0)");
				}
				case "gl_Color" -> {
					if (vs) {
						p.builtinInputs.add("iris_Color");
						emitText(out, "iris_Color");
					} else {
						addVarying(p.ins, "iris_FrontColor", "vec4");
						emitText(out, "iris_FrontColor");
					}
				}
				case "gl_FrontColor" -> {
					addVarying(p.outs, "iris_FrontColor", "vec4");
					emitText(out, "iris_FrontColor");
				}
				case "gl_Normal" -> {
					p.builtinInputs.add("iris_Normal");
					emitText(out, "iris_Normal");
				}
				case "gl_MultiTexCoord0" -> {
					p.builtinInputs.add("iris_UV0");
					emitText(out, "vec4(iris_UV0, 0.0, 1.0)");
				}
				case "gl_MultiTexCoord1", "gl_MultiTexCoord2" -> {
					p.builtinInputs.add("iris_UV2");
					emitText(out, "vec4(iris_UV2, 0.0, 1.0)");
				}
				case "gl_MultiTexCoord3", "gl_MultiTexCoord4", "gl_MultiTexCoord5", "gl_MultiTexCoord6", "gl_MultiTexCoord7" ->
					emitText(out, "vec4(0.0, 0.0, 0.0, 1.0)");
				case "gl_ModelViewMatrix" -> uniform(out, p, "iris_ModelViewMat");
				case "gl_ProjectionMatrix" -> uniform(out, p, "iris_ProjMat");
				case "gl_NormalMatrix" -> uniform(out, p, "iris_NormalMat");
				case "gl_ModelViewMatrixInverse" -> uniform(out, p, "iris_ModelViewMatInverse");
				case "gl_ProjectionMatrixInverse" -> uniform(out, p, "iris_ProjMatInverse");
				case "gl_ModelViewProjectionMatrix" -> {
					p.builtinUniforms.add("iris_ProjMat");
					p.builtinUniforms.add("iris_ModelViewMat");
					emitText(out, "(iris_ProjMat * iris_ModelViewMat)");
				}
				case "gl_Fog" -> uniform(out, p, "iris_Fog");
				case "gl_FogFragCoord" -> {
					addVarying(vs ? p.outs : p.ins, "iris_FogFragCoord", "float");
					emitText(out, "iris_FogFragCoord");
				}
				case "ftransform" -> {
					int open = nextSig(t, i + 1);
					int close = open < t.size() && t.get(open).is("(") ? nextSig(t, open + 1) : -1;
					if (close < 0 || !t.get(close).is(")")) throw new PackException("ftransform must be called as ftransform()");
					p.builtinInputs.add("iris_Position");
					p.builtinUniforms.add("iris_ChunkOffset");
					p.builtinUniforms.add("iris_ProjMat");
					p.builtinUniforms.add("iris_ModelViewMat");
					emitText(out, "(iris_ProjMat * (iris_ModelViewMat * vec4(iris_Position + iris_ChunkOffset, 1.0)))");
					i = close;
				}
				case "gl_TextureMatrix", "gl_TexCoord", "gl_FragData" -> i = indexed(t, i, out, p);
				case "gl_FragColor" -> {
					if (!fs) throw new PackException("gl_FragColor outside a fragment shader");
					p.fragData.add(0);
					emitText(out, "iris_FragData0");
				}
				case "gl_VertexID" -> emitText(out, "gl_VertexIndex");
				case "gl_InstanceID" -> emitText(out, "gl_InstanceIndex");
				default -> out.add(k);
			}
		}
		return out;
	}

	/** Core uniform names the pack uses for something of its own (a local, a parameter, a non-uniform global). */
	private static Set<String> ownCoreUniformNames(List<Tok> t) {
		Set<String> own = new HashSet<>();
		for (int i = 0; i < t.size(); i++) {
			Tok k = t.get(i);
			if (k.kind != Tok.IDENT || !CORE_UNIFORMS.containsKey(k.s)) continue;
			int type = prevSig(t, i - 1);
			if (type < 0 || t.get(type).kind != Tok.IDENT || !isTypeName(t.get(type).s)) continue;
			int before = prevSig(t, type - 1);
			if (before >= 0 && t.get(before).is("uniform")) continue;
			own.add(k.s);
		}
		return own;
	}

	private static boolean isTypeName(String s) {
		return s.equals("float") || s.equals("int") || s.matches("[iu]?vec[234]|mat[234](x[234])?");
	}

	private static void uniform(List<Tok> out, Parsed p, String name) {
		p.builtinUniforms.add(name);
		emitText(out, name);
	}

	private static void addVarying(Map<String, Varying> map, String name, String type) {
		map.putIfAbsent(name, new Varying(name, type, "", "", -1));
	}

	/** gl_TextureMatrix[n], gl_TexCoord[n], gl_FragData[n]: constant indices become separate names. */
	private static int indexed(List<Tok> t, int i, List<Tok> out, Parsed p) {
		String name = t.get(i).s;
		int open = nextSig(t, i + 1);
		if (open >= t.size() || !t.get(open).is("[")) throw new PackException(name + " used without an index");
		int close = match(t, open);
		StringBuilder idx = new StringBuilder();
		for (int k = open + 1; k < close; k++) idx.append(t.get(k).s);
		int n;
		try {
			n = Integer.parseInt(idx.toString().trim());
		} catch (NumberFormatException e) {
			throw new PackException(name + "[" + idx.toString().trim() + "] needs a constant index");
		}
		switch (name) {
			case "gl_TextureMatrix" -> uniform(out, p, n == 0 ? "iris_TextureMat" : "iris_LightmapTextureMatrix");
			case "gl_TexCoord" -> {
				String v = "iris_TexCoord" + n;
				addVarying(p.stage == Stage.VERTEX ? p.outs : p.ins, v, "vec4");
				emitText(out, v);
			}
			default -> {
				if (p.stage != Stage.FRAGMENT) throw new PackException("gl_FragData outside a fragment shader");
				if (n < 0 || n > 7) throw new PackException("gl_FragData[" + n + "]: Metal has 8 colour outputs");
				p.fragData.add(n);
				emitText(out, "iris_FragData" + n);
			}
		}
		return close;
	}

	/** Splits the token stream into top-level statements: declarations end at ';', functions at their closing brace. */
	private static void splitStatements(List<Tok> t, Parsed p) {
		List<Tok> cur = new ArrayList<>();
		int i = 0;
		while (i < t.size()) {
			Tok k = t.get(i);
			if (k.is("{")) {
				int close = match(t, i);
				int prev = prevSig(cur, cur.size() - 1);
				boolean function = prev >= 0 && cur.get(prev).is(")");
				for (int j = i; j <= close; j++) cur.add(t.get(j));
				i = close + 1;
				if (function) {
					p.stmts.add(new Stmt(cur));
					cur = new ArrayList<>();
				}
				continue;
			}
			cur.add(k);
			i++;
			if (k.is(";")) {
				p.stmts.add(new Stmt(cur));
				cur = new ArrayList<>();
			}
		}
		if (!cur.isEmpty()) p.stmts.add(new Stmt(cur));
	}

	private static Decl parseDecl(List<Tok> toks) {
		List<Tok> s = new ArrayList<>();
		for (Tok k : toks) if (k.kind != Tok.WS) s.add(k);
		if (s.isEmpty() || !s.get(s.size() - 1).is(";")) return null;
		for (Tok k : s) if (k.is("{")) return null; // struct, interface block: left alone
		Decl d = new Decl();
		int i = 0;
		while (i < s.size()) {
			Tok k = s.get(i);
			if (k.is("layout")) {
				int open = i + 1;
				if (open >= s.size() || !s.get(open).is("(")) return null;
				int close = match(s, open);
				StringBuilder l = new StringBuilder();
				for (int j = i; j <= close; j++) l.append(s.get(j).s).append(j == i ? "" : " ");
				d.layout = l.toString();
				for (int j = open + 1; j + 2 < close; j++) {
					if (s.get(j).is("location") && s.get(j + 1).is("=")) d.location = Integer.decode(s.get(j + 2).s);
				}
				i = close + 1;
			} else if (STORAGE.contains(k.s)) {
				if (d.storage == null || d.storage.equals("const")) d.storage = k.s;
				i++;
			} else if (INTERPOLATION.contains(k.s) || PRECISION.contains(k.s)) {
				d.qualifiers.add(k.s);
				i++;
			} else {
				break;
			}
		}
		if (d.storage == null || d.storage.equals("const") || i >= s.size() || s.get(i).kind != Tok.IDENT) return null;
		d.type = s.get(i++).s;
		if (i < s.size() && s.get(i).is("[")) {
			int close = match(s, i);
			StringBuilder a = new StringBuilder();
			for (int j = i; j <= close; j++) a.append(s.get(j).s);
			d.type += a;
			i = close + 1;
		}
		while (i < s.size() && s.get(i).kind == Tok.IDENT) {
			String name = s.get(i++).s;
			String array = "";
			if (i < s.size() && s.get(i).is("[")) {
				int close = match(s, i);
				StringBuilder a = new StringBuilder();
				for (int j = i; j <= close; j++) a.append(s.get(j).s);
				array = a.toString();
				i = close + 1;
			}
			String init = null;
			if (i < s.size() && s.get(i).is("=")) {
				int depth = 0;
				StringBuilder v = new StringBuilder();
				i++;
				while (i < s.size()) {
					Tok k = s.get(i);
					if (k.is("(") || k.is("[") || k.is("{")) depth++;
					if (k.is(")") || k.is("]") || k.is("}")) depth--;
					if (depth == 0 && (k.is(",") || k.is(";"))) break;
					v.append(k.s).append(' ');
					i++;
				}
				init = v.toString().trim();
			}
			d.declarators.add(new Declarator(name, array, init));
			if (i < s.size() && s.get(i).is(",")) i++;
			else break;
		}
		if (d.declarators.isEmpty()) return null;
		return d;
	}

	private static void collect(Stmt s, Parsed p) {
		Decl d = s.decl;
		String storage = d.storage;
		boolean vs = p.stage == Stage.VERTEX;
		boolean fs = p.stage == Stage.FRAGMENT;
		String interp = String.join(" ", d.qualifiers.stream().filter(INTERPOLATION::contains).toList());
		if (storage.equals("attribute") && !vs) throw new PackException("'attribute' outside a vertex shader");
		boolean input = storage.equals("in") || storage.equals("attribute") || (storage.equals("varying") && fs);
		boolean output = storage.equals("out") || (storage.equals("varying") && vs);
		if (storage.equals("varying") && !vs && !fs) throw new PackException("'varying' in a " + p.stage + " shader");
		if (!input && !output) return;
		if (p.stage == Stage.COMPUTE) return;
		for (Declarator dc : d.declarators) {
			Varying v = new Varying(dc.name, d.type, interp, dc.array, d.location);
			if (input) {
				if (vs && ATTRIBUTE_TYPES.containsKey(dc.name)) {
					continue; // a core-profile attribute (vaPosition...) we declare ourselves
				}
				p.ins.put(dc.name, v);
			} else {
				p.outs.put(dc.name, v);
			}
		}
	}

	// ---------------------------------------------------------------- link and emit

	/**
	 * Gives every varying passed from {@code from} to {@code to} the same location in both, by name; inputs {@code to} reads that
	 * {@code from} never writes become plain globals (GL would leave them undefined too).
	 */
	public static void link(Parsed from, Parsed to, Map<String, Integer> fromOut, Map<String, Integer> toIn) {
		int next = 0;
		for (Varying v : from.outs.values()) {
			fromOut.put(v.name, next);
			next += v.slots();
		}
		if (to == null) return;
		for (Varying v : to.ins.values()) {
			Integer loc = fromOut.get(v.name);
			if (loc == null) {
				to.warnings.add("input " + v.name + " isn't written by the " + from.stage.name().toLowerCase() + " shader");
				continue;
			}
			Varying o = from.outs.get(v.name);
			if (!o.type.equals(v.type) || !o.array.equals(v.array)) {
				throw new PackException("varying " + v.name + " is " + o.type + o.array + " in the " + from.stage.name().toLowerCase()
					+ " shader but " + v.type + v.array + " in the " + to.stage.name().toLowerCase() + " shader");
			}
			toIn.put(v.name, loc);
		}
	}

	/** The final GLSL 460 text. {@code inLocations}/{@code outLocations} come from {@link #link}; null means none linked. */
	public static String emit(Parsed p, Map<String, Integer> inLocations, Map<String, Integer> outLocations) {
		StringBuilder out = new StringBuilder();
		out.append("#version 460\n");
		if (!p.builtinUniforms.isEmpty() && p.builtinUniforms.contains("iris_Fog")) {
			out.append("struct iris_FogParameters { vec4 color; float density; float start; float end; float scale; };\n");
		}
		for (String u : p.builtinUniforms) out.append("uniform ").append(UNIFORM_TYPES.get(u)).append(' ').append(u).append(";\n");
		if (p.stage == Stage.VERTEX) {
			for (String a : p.builtinInputs) {
				out.append("layout(location = ").append(ATTRIBUTE_LOCATIONS.get(a)).append(") in ").append(ATTRIBUTE_TYPES.get(a))
					.append(' ').append(a).append(";\n");
			}
		}
		if (p.stage == Stage.FRAGMENT) {
			for (int n : p.fragData) out.append("layout(location = ").append(n).append(") out vec4 iris_FragData").append(n).append(";\n");
		}
		// varyings introduced by builtins (gl_FrontColor, gl_TexCoord[n], gl_FogFragCoord) have no pack declaration
		Set<String> declared = new LinkedHashSet<>();
		for (Stmt s : p.stmts) if (s.decl != null) for (Declarator dc : s.decl.declarators) declared.add(dc.name);
		for (Varying v : p.outs.values()) if (!declared.contains(v.name)) out.append(varyingDecl(p, v, false, inLocations, outLocations));
		for (Varying v : p.ins.values()) if (!declared.contains(v.name)) out.append(varyingDecl(p, v, true, inLocations, outLocations));

		Set<Integer> usedOut = new TreeSet<>(p.fragData);
		if (p.stage == Stage.FRAGMENT) {
			for (Varying v : p.outs.values()) if (v.explicitLocation >= 0) usedOut.add(v.explicitLocation);
		}
		int[] nextOut = {0};
		for (Stmt s : p.stmts) {
			if (s.decl == null) {
				for (Tok k : s.toks) out.append(k.s);
				continue;
			}
			Decl d = s.decl;
			boolean vs = p.stage == Stage.VERTEX;
			boolean fs = p.stage == Stage.FRAGMENT;
			boolean input = d.storage.equals("in") || d.storage.equals("attribute") || (d.storage.equals("varying") && fs);
			boolean output = d.storage.equals("out") || (d.storage.equals("varying") && vs);
			out.append('\n');
			if (p.stage == Stage.COMPUTE || p.stage == Stage.GEOMETRY || (!input && !output)) {
				if (d.storage.equals("uniform")
					&& d.declarators.stream().anyMatch(dc -> dc.init != null || p.builtinUniforms.contains(dc.name))) {
					for (Declarator dc : d.declarators) {
						if (p.builtinUniforms.contains(dc.name)) continue; // a core uniform we already declared
						out.append(d.layout).append(' ').append(String.join(" ", d.qualifiers)).append(" uniform ").append(d.type)
							.append(' ').append(dc.name).append(dc.array).append(";\n");
					}
				} else {
					for (Tok k : s.toks) out.append(k.s);
				}
				continue;
			}
			for (Declarator dc : d.declarators) {
				if (input && vs) {
					if (ATTRIBUTE_TYPES.containsKey(dc.name)) continue;
					Integer loc = ATTRIBUTE_LOCATIONS.get(dc.name);
					if (loc == null) loc = d.location >= 0 ? d.location : 16 + attributeIndex(p, dc.name);
					out.append("layout(location = ").append(loc).append(") in ").append(d.type).append(' ').append(dc.name)
						.append(dc.array).append(";\n");
				} else if (output && fs) {
					int loc = d.location;
					if (loc < 0) {
						while (usedOut.contains(nextOut[0])) nextOut[0]++;
						loc = nextOut[0];
						usedOut.add(loc);
					}
					out.append("layout(location = ").append(loc).append(") out ").append(d.type).append(' ').append(dc.name)
						.append(dc.array).append(";\n");
				} else {
					Varying v = (input ? p.ins : p.outs).get(dc.name);
					out.append(varyingDecl(p, v, input, inLocations, outLocations));
				}
			}
		}
		return out.toString();
	}

	private static int attributeIndex(Parsed p, String name) {
		int i = 0;
		for (String n : p.ins.keySet()) {
			if (n.equals(name)) return i;
			if (!ATTRIBUTE_LOCATIONS.containsKey(n)) i++;
		}
		return i;
	}

	private static String varyingDecl(Parsed p, Varying v, boolean input, Map<String, Integer> inLocations, Map<String, Integer> outLocations) {
		Map<String, Integer> locs = input ? inLocations : outLocations;
		Integer loc = locs == null ? null : locs.get(v.name);
		String interp = v.interpolation.isEmpty() ? "" : v.interpolation + " ";
		if (loc == null) {
			// unlinked: an output nothing reads stays an output (Metal ignores it); an input nothing writes becomes a global
			if (input) return v.type + " " + v.name + v.array + ";\n";
			return "layout(location = " + (31 - Math.abs(v.name.hashCode() % 8)) + ") " + interp + "out " + v.type + " " + v.name + v.array + ";\n";
		}
		return "layout(location = " + loc + ") " + interp + (input ? "in " : "out ") + v.type + " " + v.name + v.array + ";\n";
	}
}
