package dev.dusk.metal;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import net.minecraft.client.renderer.ShaderDefines;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.spvc.Spv;
import org.lwjgl.util.spvc.SpvcMslResourceBinding;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.util.spvc.Spvc.*;

/**
 * Vanilla's GLSL 330 to Metal: the source is rewritten into Vulkan-style GLSL 450 (explicit bindings and locations),
 * compiled to SPIR-V with shaderc and turned into MSL with SPIRV-Cross, both from LWJGL.
 *
 * <p>Uniform blocks and samplers get one slot each, by name, shared by both stages; slot {@code i} is Metal buffer,
 * texture and sampler index {@code i}. Vertex attributes get the location of their name in the pipeline's vertex
 * format, and varyings are matched by name.
 */
final class ShaderTranslator {
	static final int MAX_SLOTS = 27;
	static final int KIND_UBO = 0;
	static final int KIND_SAMPLER = 1;
	static final int KIND_TEXEL_BUFFER = 2;

	private static final int MSL_VERSION_3_0 = 30000;
	private static final Pattern VERSION = Pattern.compile("(?m)^\\s*#version.*$");
	private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
	private static final Pattern LINE_COMMENT = Pattern.compile("//[^\\n]*");
	private static final Pattern UBO = Pattern.compile("layout\\s*\\(\\s*std140\\s*\\)\\s*uniform\\s+(\\w+)");
	private static final Pattern SAMPLER = Pattern.compile("(?m)^(\\s*)uniform\\s+(\\w*sampler\\w*)\\s+(\\w+)\\s*;");
	private static final Pattern INOUT = Pattern.compile(
		"^(\\s*)((?:(?:flat|smooth|noperspective|centroid)\\s+)*)(in|out)\\s+(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*(\\d+)\\s*\\])?\\s*;\\s*$");

	private ShaderTranslator() {
	}

	record Program(String vertexSource, String vertexEntry, String fragmentSource, String fragmentEntry, String[] slotNames, int[] slotKinds,
		long vertexUsed, long fragmentUsed) {
		int slotCount() {
			return this.slotNames.length;
		}

		long used() {
			return this.vertexUsed | this.fragmentUsed;
		}
	}

	static final class TranslationException extends Exception {
		TranslationException(String message) {
			super(message);
		}
	}

	static Program translate(String vertexGlsl, String fragmentGlsl, ShaderDefines defines, List<String> attributes, String name)
		throws TranslationException {
		Map<String, Integer> slots = new LinkedHashMap<>();
		List<Integer> kinds = new ArrayList<>();
		Map<String, Integer> varyings = new LinkedHashMap<>();

		String vertex = rewrite(prepare(vertexGlsl, defines), true, slots, kinds, attributes, varyings);
		String fragment = rewrite(prepare(fragmentGlsl, defines), false, slots, kinds, attributes, varyings);
		if (slots.size() > MAX_SLOTS) {
			throw new TranslationException(name + " uses " + slots.size() + " uniforms; Metal slots stop at " + MAX_SLOTS);
		}

		ByteBuffer vertexSpv = compile(vertex, true, name);
		ByteBuffer fragmentSpv;
		try {
			fragmentSpv = compile(fragment, false, name);
		} catch (TranslationException e) {
			MemoryUtil.memFree(vertexSpv);
			throw e;
		}
		try {
			Msl v = toMsl(vertexSpv, true, slots.size());
			Msl f = toMsl(fragmentSpv, false, slots.size());
			int[] kindArray = kinds.stream().mapToInt(Integer::intValue).toArray();
			return new Program(v.source, v.entry, f.source, f.entry, slots.keySet().toArray(String[]::new), kindArray, v.used, f.used);
		} finally {
			MemoryUtil.memFree(vertexSpv);
			MemoryUtil.memFree(fragmentSpv);
		}
	}

	private static final Pattern RESERVED = Pattern.compile("\\b(sampler|samplerShadow|subpassInput|texture2D|texture3D|textureCube)\\b(?!\\s*\\()");

	private static String prepare(String source, ShaderDefines defines) {
		String withDefines = GlslPreprocessor.injectDefines(source, defines);
		String noComments = LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(withDefines).replaceAll(" ")).replaceAll("");
		// `sampler` is a type keyword in Vulkan GLSL; vanilla uses it as a parameter name
		String body = RESERVED.matcher(VERSION.matcher(noComments).replaceAll("")).replaceAll("dm_$1");
		return "#version 450\n#define gl_VertexID gl_VertexIndex\n#define gl_InstanceID gl_InstanceIndex\n" + body;
	}

	private static int slot(Map<String, Integer> slots, List<Integer> kinds, String name, int kind) {
		Integer existing = slots.get(name);
		if (existing != null) {
			return existing;
		}
		int slot = slots.size();
		slots.put(name, slot);
		kinds.add(kind);
		return slot;
	}

	private static String rewrite(String source, boolean vertex, Map<String, Integer> slots, List<Integer> kinds, List<String> attributes,
		Map<String, Integer> varyings) {
		Matcher ubo = UBO.matcher(source);
		StringBuilder sb = new StringBuilder();
		while (ubo.find()) {
			int slot = slot(slots, kinds, ubo.group(1), KIND_UBO);
			ubo.appendReplacement(sb, "layout(std140, binding = " + slot + ") uniform " + ubo.group(1));
		}
		ubo.appendTail(sb);

		Matcher sampler = SAMPLER.matcher(sb.toString());
		StringBuilder sb2 = new StringBuilder();
		while (sampler.find()) {
			String type = sampler.group(2);
			int kind = type.endsWith("samplerBuffer") ? KIND_TEXEL_BUFFER : KIND_SAMPLER;
			int slot = slot(slots, kinds, sampler.group(3), kind);
			sampler.appendReplacement(sb2, Matcher.quoteReplacement(sampler.group(1) + "layout(binding = " + slot + ") uniform " + type + " " + sampler.group(3) + ";"));
		}
		sampler.appendTail(sb2);

		StringBuilder out = new StringBuilder(sb2.length() + 256);
		int depth = 0;
		int nextVarying = varyings.values().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
		int nextUnmatched = 64;
		for (String line : sb2.toString().split("\n", -1)) {
			Matcher m = depth == 0 ? INOUT.matcher(line) : null;
			if (m != null && m.matches()) {
				String indent = m.group(1);
				String qualifiers = m.group(2);
				boolean in = m.group(3).equals("in");
				String type = m.group(4);
				String varName = m.group(5);
				int count = m.group(6) != null ? Integer.parseInt(m.group(6)) : 1;
				String array = m.group(6) != null ? "[" + m.group(6) + "]" : "";
				if (vertex && in) {
					int location = attributes.indexOf(varName);
					if (location < 0) {
						line = indent + "const " + type + " " + varName + array + " = " + type + array + "(0);";
					} else {
						line = indent + "layout(location = " + location + ") in " + type + " " + varName + array + ";";
					}
				} else if (vertex) {
					int location = nextVarying;
					varyings.put(varName, location);
					nextVarying += locations(type) * count;
					line = indent + "layout(location = " + location + ") " + qualifiers + "out " + type + " " + varName + array + ";";
				} else if (in) {
					Integer location = varyings.get(varName);
					if (location == null) {
						// written by no vertex shader: GL reads it as undefined, Metal would refuse the pipeline
						location = nextUnmatched;
						nextUnmatched += locations(type) * count;
						line = indent + type + " " + varName + array + ";";
					} else {
						line = indent + "layout(location = " + location + ") " + qualifiers + "in " + type + " " + varName + array + ";";
					}
				} else {
					line = indent + "layout(location = 0) " + qualifiers + "out " + type + " " + varName + array + ";";
				}
			}
			for (int i = 0; i < line.length(); i++) {
				char c = line.charAt(i);
				if (c == '{') {
					depth++;
				} else if (c == '}') {
					depth--;
				}
			}
			out.append(line).append('\n');
		}
		return out.toString();
	}

	private static int locations(String type) {
		return switch (type) {
			case "mat2", "dmat2", "mat2x2", "mat2x3", "mat2x4" -> 2;
			case "mat3", "dmat3", "mat3x2", "mat3x3", "mat3x4" -> 3;
			case "mat4", "dmat4", "mat4x2", "mat4x3", "mat4x4" -> 4;
			default -> 1;
		};
	}

	private static ByteBuffer compile(String source, boolean vertex, String name) throws TranslationException {
		long compiler = shaderc_compiler_initialize();
		long options = shaderc_compile_options_initialize();
		try {
			shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
			shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_performance);
			long result = shaderc_compile_into_spv(compiler, source, vertex ? shaderc_vertex_shader : shaderc_fragment_shader,
				name + (vertex ? ".vsh" : ".fsh"), "main", options);
			try {
				if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
					throw new TranslationException("GLSL (" + (vertex ? "vertex" : "fragment") + ") " + name + ": "
						+ shaderc_result_get_error_message(result));
				}
				ByteBuffer bytes = shaderc_result_get_bytes(result);
				ByteBuffer copy = MemoryUtil.memAlloc(bytes.remaining());
				copy.put(bytes).flip();
				return copy;
			} finally {
				shaderc_result_release(result);
			}
		} finally {
			shaderc_compile_options_release(options);
			shaderc_compiler_release(compiler);
		}
	}

	private record Msl(String source, String entry, long used) {
	}

	private static Msl toMsl(ByteBuffer spirv, boolean vertex, int slotCount) throws TranslationException {
		int model = vertex ? Spv.SpvExecutionModelVertex : Spv.SpvExecutionModelFragment;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer code = spirv.asIntBuffer();
			PointerBuffer out = stack.callocPointer(1);
			check(0L, spvc_context_create(out), "create context");
			long context = out.get(0);
			try {
				check(context, spvc_context_parse_spirv(context, code, code.remaining(), out), "parse");
				long ir = out.get(0);
				check(context, spvc_context_create_compiler(context, SPVC_BACKEND_MSL, ir, SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, out), "create compiler");
				long compiler = out.get(0);

				check(context, spvc_compiler_create_compiler_options(compiler, out), "create options");
				long options = out.get(0);
				spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_MSL_VERSION, MSL_VERSION_3_0);
				spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_MSL_PLATFORM, SPVC_MSL_PLATFORM_MACOS);
				spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_MSL_TEXTURE_BUFFER_NATIVE, true);
				// GL's bottom-up framebuffer layout, so scissor rects, gl_FragCoord and readbacks match the GL backend
				spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_FLIP_VERTEX_Y, vertex);
				// GL clip space has z in -w..w, Metal's 0..w
				spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_FIXUP_DEPTH_CONVENTION, vertex);
				check(context, spvc_compiler_install_compiler_options(compiler, options), "install options");

				for (int i = 0; i < slotCount; i++) {
					bind(stack, compiler, model, i);
				}

				check(context, spvc_compiler_compile(compiler, out), "compile");
				String source = MemoryUtil.memUTF8(out.get(0));
				long used = 0L;
				for (int i = 0; i < slotCount; i++) {
					if (spvc_compiler_msl_is_resource_used(compiler, model, 0, i)) {
						used |= 1L << i;
					}
				}
				String entry = spvc_compiler_get_cleansed_entry_point_name(compiler, "main", model);
				return new Msl(source, entry, used);
			} finally {
				spvc_context_destroy(context);
			}
		}
	}

	private static void bind(MemoryStack stack, long compiler, int model, int slot) {
		SpvcMslResourceBinding resource = SpvcMslResourceBinding.calloc(stack);
		spvc_msl_resource_binding_init(resource);
		resource.stage(model).desc_set(0).binding(slot).msl_buffer(slot).msl_texture(slot).msl_sampler(slot);
		spvc_compiler_msl_add_resource_binding(compiler, resource);
	}

	private static void check(long context, int result, String step) throws TranslationException {
		if (result != SPVC_SUCCESS) {
			String detail = context != 0L ? spvc_context_get_last_error_string(context) : "error " + result;
			throw new TranslationException("SPIRV-Cross could not " + step + ": " + detail);
		}
	}
}
