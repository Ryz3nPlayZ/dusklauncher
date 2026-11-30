package mcopt.metal.pack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The macros Iris defines for every pack program, so packs take the same code paths they take under Iris. Only features we
 * implement (or will before shipping) are claimed; claiming a feature the renderer lacks sends the pack down a path that breaks.
 */
public final class PackMacros {
	/** Iris's WorldRenderingPhase order; the macro value is the ordinal. */
	private static final String[] RENDER_STAGES = {"NONE", "SKY", "SUNSET", "CUSTOM_SKY", "SUN", "MOON", "STARS", "VOID",
		"TERRAIN_SOLID", "TERRAIN_CUTOUT_MIPPED", "TERRAIN_CUTOUT", "ENTITIES", "BLOCK_ENTITIES", "DESTROY", "OUTLINE", "DEBUG",
		"HAND_SOLID", "TERRAIN_TRANSLUCENT", "TRIPWIRE", "PARTICLES", "CLOUDS", "RAIN_SNOW", "WORLD_BORDER", "HAND_TRANSLUCENT"};

	private static final String[] FEATURES = {"SEPARATE_HARDWARE_SAMPLERS", "PER_BUFFER_BLENDING", "COMPUTE_SHADERS",
		"ENTITY_TRANSLUCENT", "SSBO", "CUSTOM_TEXTURES", "CUSTOM_IMAGES", "HIGHER_SHADOWCOLOR", "CUSTOM_TEXTURE_NAME",
		"BLOCK_EMISSION_ATTRIBUTE"};

	private PackMacros() {
	}

	/** Macros shared by every program of a pack in the given dimension folder ("world0", "world-1", ... or "" for none). */
	public static Map<String, String> standard(String stageDefine) {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("MC_VERSION", "260300");
		m.put("MC_GL_VERSION", "460");
		m.put("MC_GLSL_VERSION", "460");
		m.put("MC_OS_MAC", "");
		m.put("MC_GL_VENDOR_OTHER", "");
		m.put("MC_GL_RENDERER_OTHER", "");
		m.put("IS_IRIS", "");
		m.put("IRIS_VERSION", "11000");
		m.put("IRIS_TAG_SUPPORT", "2");
		for (String f : FEATURES) m.put("IRIS_FEATURE_" + f, "");
		m.put("MC_NORMAL_MAP", "");
		m.put("MC_SPECULAR_MAP", "");
		m.put("MC_RENDER_QUALITY", "1.0");
		m.put("MC_SHADOW_QUALITY", "1.0");
		m.put("MC_HAND_DEPTH", "0.125");
		for (int i = 0; i < RENDER_STAGES.length; i++) m.put("MC_RENDER_STAGE_" + RENDER_STAGES[i], Integer.toString(i));
		if (stageDefine != null) m.put(stageDefine, "");
		return m;
	}
}
