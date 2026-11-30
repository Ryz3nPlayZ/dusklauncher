package mcopt.metal.pack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.spvc.Spv;
import org.lwjgl.util.spvc.SpvcMslConstexprSampler;
import org.lwjgl.util.spvc.SpvcReflectedResource;

import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.util.spvc.Spvc.*;

/**
 * Compiles one pack program (a vertex+fragment pair, or a compute shader) to Metal Shading Language: our preprocessor, glslang's
 * preprocessor (via shaderc), {@link GlslTransformer}, glslang to SPIR-V, then SPIRV-Cross to MSL with reflection of everything the
 * renderer has to feed. Uses no Minecraft classes, so it runs offline ({@link PackCheck}).
 */
public final class PackCompiler {
	/** Vertex buffers sit above everything a pack shader can use (MetalConst.VERTEX_BUFFER_BASE). */
	public static final int VERTEX_BUFFER_BASE = 27;

	public record Texture(String name, int texture, int sampler, boolean constexprSampler, boolean depth, boolean storage, int dim) {
	}

	public record Member(String name, int offset, int size) {
	}

	public record Block(String name, int buffer, int size, List<Member> members, boolean storage) {
	}

	public record Stage(GlslTransformer.Stage stage, String glsl, String msl, String entry, List<Texture> textures, List<Block> blocks,
		Map<String, Integer> inputs) {
	}

	public record Program(String name, List<Stage> stages, List<String> pragmas, List<String> warnings) {
	}

	private final long compiler;

	public PackCompiler() {
		this.compiler = shaderc_compiler_initialize();
		if (this.compiler == 0) throw new PackException("shaderc failed to start");
	}

	public void close() {
		shaderc_compiler_release(this.compiler);
	}

	/** {@code vsh}/{@code fsh} are pack paths; either may be null (a program needs both to draw, which the caller decides). */
	public Program compileGraphics(PackSource pack, String name, String vsh, String fsh, Map<String, String> macros) {
		List<String> pragmas = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		GlslTransformer.Parsed v = vsh == null ? null : parse(pack, vsh, GlslTransformer.Stage.VERTEX, macros);
		GlslTransformer.Parsed f = fsh == null ? null : parse(pack, fsh, GlslTransformer.Stage.FRAGMENT, macros);
		Map<String, Integer> vOut = new LinkedHashMap<>();
		Map<String, Integer> fIn = new LinkedHashMap<>();
		if (v != null) GlslTransformer.link(v, f, vOut, fIn);
		List<Stage> stages = new ArrayList<>();
		if (v != null) {
			warnings.addAll(v.warnings);
			stages.add(finish(pack, vsh, v, null, vOut));
		}
		if (f != null) {
			pragmas.addAll(f.pragmas);
			warnings.addAll(f.warnings);
			stages.add(finish(pack, fsh, f, v == null ? null : fIn, null));
		}
		return new Program(name, stages, pragmas, warnings);
	}

	public Program compileCompute(PackSource pack, String name, String csh, Map<String, String> macros) {
		GlslTransformer.Parsed c = parse(pack, csh, GlslTransformer.Stage.COMPUTE, macros);
		return new Program(name, List.of(finish(pack, csh, c, null, null)), c.pragmas, c.warnings);
	}

	private GlslTransformer.Parsed parse(PackSource pack, String path, GlslTransformer.Stage stage, Map<String, String> macros) {
		PackPreprocessor.Prepared prepared = PackPreprocessor.prepare(pack, path, macros);
		String text = preprocess(prepared.text(), path, stage);
		try {
			return GlslTransformer.parse(text, stage, prepared.declaredVersion());
		} catch (PackException e) {
			throw new PackException(path + ": " + e.getMessage(), e);
		}
	}

	private Stage finish(PackSource pack, String path, GlslTransformer.Parsed p, Map<String, Integer> in, Map<String, Integer> out) {
		String glsl = GlslTransformer.emit(p, in, out);
		ByteBuffer spirv = toSpirv(glsl, path, p.stage);
		try {
			return toMsl(spirv, glsl, p.stage);
		} finally {
			MemoryUtil.memFree(spirv);
		}
	}

	private static int kind(GlslTransformer.Stage stage) {
		return switch (stage) {
			case VERTEX -> shaderc_glsl_vertex_shader;
			case FRAGMENT -> shaderc_glsl_fragment_shader;
			case COMPUTE -> shaderc_glsl_compute_shader;
			case GEOMETRY -> shaderc_glsl_geometry_shader;
		};
	}

	private String preprocess(String text, String path, GlslTransformer.Stage stage) {
		long options = shaderc_compile_options_initialize();
		try {
			shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
			long result = compile(text, path, stage, options, true);
			try {
				if (shaderc_result_get_compilation_status(result) != 0) {
					throw new PackException(path + ": preprocessor: " + shaderc_result_get_error_message(result).trim());
				}
				ByteBuffer bytes = shaderc_result_get_bytes(result);
				return bytes == null ? "" : MemoryUtil.memUTF8(bytes, bytes.remaining());
			} finally {
				shaderc_result_release(result);
			}
		} finally {
			shaderc_compile_options_release(options);
		}
	}

	/** Sources are far bigger than LWJGL's 64 KiB thread stack, so they go through malloc'd buffers. */
	private long compile(String source, String path, GlslTransformer.Stage stage, long options, boolean preprocessOnly) {
		ByteBuffer src = MemoryUtil.memUTF8(source, false);
		ByteBuffer name = MemoryUtil.memUTF8(path, true);
		ByteBuffer entry = MemoryUtil.memUTF8("main", true);
		try {
			return preprocessOnly ? shaderc_compile_into_preprocessed_text(this.compiler, src, kind(stage), name, entry, options)
				: shaderc_compile_into_spv(this.compiler, src, kind(stage), name, entry, options);
		} finally {
			MemoryUtil.memFree(src);
			MemoryUtil.memFree(name);
			MemoryUtil.memFree(entry);
		}
	}

	private ByteBuffer toSpirv(String glsl, String path, GlslTransformer.Stage stage) {
		long options = shaderc_compile_options_initialize();
		try {
			shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
			// loose uniforms (every pack uses them) go into one default block instead of being an error
			shaderc_compile_options_set_vulkan_rules_relaxed(options, true);
			shaderc_compile_options_set_auto_bind_uniforms(options, true);
			shaderc_compile_options_set_auto_map_locations(options, true);
			shaderc_compile_options_set_binding_base(options, shaderc_uniform_kind_texture, 0);
			shaderc_compile_options_set_binding_base(options, shaderc_uniform_kind_sampler, 0);
			shaderc_compile_options_set_binding_base(options, shaderc_uniform_kind_image, 64);
			shaderc_compile_options_set_binding_base(options, shaderc_uniform_kind_buffer, 96);
			shaderc_compile_options_set_binding_base(options, shaderc_uniform_kind_storage_buffer, 112);
			shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_performance);
			long result = compile(glsl, path, stage, options, false);
			try {
				if (shaderc_result_get_compilation_status(result) != 0) {
					throw new PackException(path + ": " + shaderc_result_get_error_message(result).trim());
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
		}
	}

	/** Which sampler a pack texture gets when its name says how Iris would sample it; null keeps a real (runtime) sampler. */
	private static int[] constexprFor(String name, boolean depth) {
		// {min/mag filter, mip filter, address, compare}
		int linear = SPVC_MSL_SAMPLER_FILTER_LINEAR, nearest = SPVC_MSL_SAMPLER_FILTER_NEAREST;
		int clamp = SPVC_MSL_SAMPLER_ADDRESS_CLAMP_TO_EDGE, repeat = SPVC_MSL_SAMPLER_ADDRESS_REPEAT;
		if (name.startsWith("shadowtex") || name.equals("shadow") || name.equals("watershadow")) {
			return depth ? new int[] {linear, SPVC_MSL_SAMPLER_MIP_FILTER_NONE, clamp, 1} : new int[] {nearest, SPVC_MSL_SAMPLER_MIP_FILTER_NONE, clamp, 0};
		}
		if (name.startsWith("depthtex") || name.equals("gdepthtex")) {
			return new int[] {nearest, SPVC_MSL_SAMPLER_MIP_FILTER_NONE, clamp, depth ? 1 : 0};
		}
		if (name.equals("noisetex")) return new int[] {linear, SPVC_MSL_SAMPLER_MIP_FILTER_NONE, repeat, 0};
		if (name.startsWith("colortex") || name.startsWith("shadowcolor") || name.startsWith("gaux") || name.equals("gcolor")
			|| name.equals("gdepth") || name.equals("gnormal") || name.equals("composite") || name.equals("gaux")) {
			return new int[] {linear, SPVC_MSL_SAMPLER_MIP_FILTER_LINEAR, clamp, 0};
		}
		return null;
	}

	private Stage toMsl(ByteBuffer spirvBytes, String glsl, GlslTransformer.Stage stage) {
		int model = switch (stage) {
			case VERTEX -> Spv.SpvExecutionModelVertex;
			case FRAGMENT -> Spv.SpvExecutionModelFragment;
			case COMPUTE -> Spv.SpvExecutionModelGLCompute;
			case GEOMETRY -> Spv.SpvExecutionModelGeometry;
		};
		IntBuffer spirv = spirvBytes.asIntBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer out = stack.callocPointer(1);
			check(0, spvc_context_create(out), "context");
			long context = out.get(0);
			try {
				check(context, spvc_context_parse_spirv(context, spirv, spirv.remaining(), out), "parse");
				long ir = out.get(0);
				check(context, spvc_context_create_compiler(context, SPVC_BACKEND_MSL, ir, SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, out), "compiler");
				long compiler = out.get(0);
				check(context, spvc_compiler_create_compiler_options(compiler, out), "options");
				long options = out.get(0);
				spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_MSL_VERSION, 30000);
				spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_MSL_PLATFORM, SPVC_MSL_PLATFORM_MACOS);
				spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_MSL_TEXTURE_BUFFER_NATIVE, true);
				if (stage == GlslTransformer.Stage.VERTEX) {
					spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_FLIP_VERTEX_Y, true);
					spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_FIXUP_DEPTH_CONVENTION, true);
				}
				check(context, spvc_compiler_install_compiler_options(compiler, options), "install options");

				check(context, spvc_compiler_create_shader_resources(compiler, out), "resources");
				long resources = out.get(0);
				SpvcReflectedResource.Buffer sampled = list(stack, resources, SPVC_RESOURCE_TYPE_SAMPLED_IMAGE);
				for (SpvcReflectedResource r : sampled) {
					String name = r.nameString();
					boolean depth = spvc_type_get_image_is_depth(spvc_compiler_get_type_handle(compiler, r.base_type_id()));
					int[] c = constexprFor(name, depth);
					if (c == null) continue;
					SpvcMslConstexprSampler s = SpvcMslConstexprSampler.calloc(stack);
					spvc_msl_constexpr_sampler_init(s);
					s.min_filter(c[0]).mag_filter(c[0]).mip_filter(c[1]).s_address(c[2]).t_address(c[2]).r_address(c[2]);
					if (c[3] != 0) s.compare_enable(true).compare_func(SPVC_MSL_SAMPLER_COMPARE_FUNC_LESS_EQUAL);
					check(context, spvc_compiler_msl_remap_constexpr_sampler(compiler, r.id(), s), "constexpr sampler " + name);
				}

				check(context, spvc_compiler_compile(compiler, out), "compile");
				String msl = MemoryUtil.memUTF8(out.get(0));
				String entry = spvc_compiler_get_cleansed_entry_point_name(compiler, "main", model);

				List<Texture> textures = new ArrayList<>();
				for (SpvcReflectedResource r : sampled) textures.add(texture(compiler, r, false));
				for (SpvcReflectedResource r : list(stack, resources, SPVC_RESOURCE_TYPE_STORAGE_IMAGE)) textures.add(texture(compiler, r, true));
				List<Block> blocks = new ArrayList<>();
				for (SpvcReflectedResource r : list(stack, resources, SPVC_RESOURCE_TYPE_UNIFORM_BUFFER)) blocks.add(block(stack, compiler, r, false));
				for (SpvcReflectedResource r : list(stack, resources, SPVC_RESOURCE_TYPE_STORAGE_BUFFER)) blocks.add(block(stack, compiler, r, true));
				Map<String, Integer> inputs = new LinkedHashMap<>();
				if (stage == GlslTransformer.Stage.VERTEX) {
					for (SpvcReflectedResource r : list(stack, resources, SPVC_RESOURCE_TYPE_STAGE_INPUT)) {
						inputs.put(r.nameString(), spvc_compiler_get_decoration(compiler, r.id(), Spv.SpvDecorationLocation));
					}
				}
				return new Stage(stage, glsl, msl, entry, textures, blocks, inputs);
			} finally {
				spvc_context_destroy(context);
			}
		}
	}

	private static SpvcReflectedResource.Buffer list(MemoryStack stack, long resources, int type) {
		PointerBuffer ptr = stack.callocPointer(1);
		PointerBuffer count = stack.callocPointer(1);
		spvc_resources_get_resource_list_for_type(resources, type, ptr, count);
		return SpvcReflectedResource.create(ptr.get(0), (int) count.get(0));
	}

	private static Texture texture(long compiler, SpvcReflectedResource r, boolean storage) {
		long type = spvc_compiler_get_type_handle(compiler, r.base_type_id());
		String name = r.nameString();
		int tex = spvc_compiler_msl_get_automatic_resource_binding(compiler, r.id());
		int smp = storage ? -1 : spvc_compiler_msl_get_automatic_resource_binding_secondary(compiler, r.id());
		boolean depth = spvc_type_get_image_is_depth(type);
		return new Texture(name, tex, smp, !storage && constexprFor(name, depth) != null, depth, storage, spvc_type_get_image_dimension(type));
	}

	private static Block block(MemoryStack stack, long compiler, SpvcReflectedResource r, boolean storage) {
		long type = spvc_compiler_get_type_handle(compiler, r.base_type_id());
		PointerBuffer size = stack.callocPointer(1);
		spvc_compiler_get_declared_struct_size(compiler, type, size);
		int n = spvc_type_get_num_member_types(type);
		List<Member> members = new ArrayList<>(n);
		IntBuffer offset = stack.callocInt(1);
		PointerBuffer msize = stack.callocPointer(1);
		for (int i = 0; i < n; i++) {
			spvc_compiler_type_struct_member_offset(compiler, type, i, offset);
			spvc_compiler_get_declared_struct_member_size(compiler, type, i, msize);
			members.add(new Member(spvc_compiler_get_member_name(compiler, r.base_type_id(), i), offset.get(0), (int) msize.get(0)));
		}
		String name = r.nameString();
		if (name.isEmpty()) name = spvc_compiler_get_name(compiler, r.base_type_id());
		return new Block(name, spvc_compiler_msl_get_automatic_resource_binding(compiler, r.id()), (int) size.get(0), members, storage);
	}

	private static void check(long context, int result, String step) {
		if (result != 0) {
			throw new PackException("SPIRV-Cross " + step + ": " + (context != 0 ? spvc_context_get_last_error_string(context) : result));
		}
	}
}
