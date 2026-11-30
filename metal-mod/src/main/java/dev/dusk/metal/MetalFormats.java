package dev.dusk.metal;

import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

/** 1.21.11 blaze3d enums to raw Metal enum values. */
final class MetalFormats {
	static final int PRIMITIVE_POINT = 0;
	static final int PRIMITIVE_LINE = 1;
	static final int PRIMITIVE_LINE_STRIP = 2;
	static final int PRIMITIVE_TRIANGLE = 3;
	static final int PRIMITIVE_TRIANGLE_STRIP = 4;

	static final int PIXEL_RGBA8 = 70;
	static final int PIXEL_DEPTH32 = 252;

	private MetalFormats() {
	}

	/** LINES and QUADS arrive expanded to triangles by index buffers; fans are converted by the render pass. */
	static int primitive(VertexFormat.Mode mode) {
		return switch (mode) {
			case LINES, TRIANGLES, QUADS, TRIANGLE_FAN -> PRIMITIVE_TRIANGLE;
			case DEBUG_LINES -> PRIMITIVE_LINE;
			case DEBUG_LINE_STRIP -> PRIMITIVE_LINE_STRIP;
			case POINTS -> PRIMITIVE_POINT;
			case TRIANGLE_STRIP -> PRIMITIVE_TRIANGLE_STRIP;
		};
	}

	static int compare(DepthTestFunction function) {
		return switch (function) {
			case NO_DEPTH_TEST -> 7;
			case EQUAL_DEPTH_TEST -> 2;
			case LEQUAL_DEPTH_TEST -> 3;
			case LESS_DEPTH_TEST -> 1;
			case GREATER_DEPTH_TEST -> 4;
		};
	}

	static int blend(SourceFactor factor) {
		return switch (factor) {
			case ZERO -> 0;
			case ONE -> 1;
			case SRC_COLOR -> 2;
			case ONE_MINUS_SRC_COLOR -> 3;
			case SRC_ALPHA -> 4;
			case ONE_MINUS_SRC_ALPHA -> 5;
			case DST_COLOR -> 6;
			case ONE_MINUS_DST_COLOR -> 7;
			case DST_ALPHA -> 8;
			case ONE_MINUS_DST_ALPHA -> 9;
			case SRC_ALPHA_SATURATE -> 10;
			case CONSTANT_COLOR -> 11;
			case ONE_MINUS_CONSTANT_COLOR -> 12;
			case CONSTANT_ALPHA -> 13;
			case ONE_MINUS_CONSTANT_ALPHA -> 14;
		};
	}

	static int blend(DestFactor factor) {
		return switch (factor) {
			case ZERO -> 0;
			case ONE -> 1;
			case SRC_COLOR -> 2;
			case ONE_MINUS_SRC_COLOR -> 3;
			case SRC_ALPHA -> 4;
			case ONE_MINUS_SRC_ALPHA -> 5;
			case DST_COLOR -> 6;
			case ONE_MINUS_DST_COLOR -> 7;
			case DST_ALPHA -> 8;
			case ONE_MINUS_DST_ALPHA -> 9;
			case CONSTANT_COLOR -> 11;
			case ONE_MINUS_CONSTANT_COLOR -> 12;
			case CONSTANT_ALPHA -> 13;
			case ONE_MINUS_CONSTANT_ALPHA -> 14;
		};
	}

	static int pixelFormat(TextureFormat format) {
		return switch (format) {
			case RGBA8 -> PIXEL_RGBA8;
			case RED8 -> 10;
			case RED8I -> 14;
			case DEPTH32 -> PIXEL_DEPTH32;
		};
	}

	/**
	 * MTLVertexFormat for one element, following GL's rules: NORMAL and COLOR are normalized floats; POSITION, UV and
	 * GENERIC are floats when stored as FLOAT and integer attributes otherwise.
	 */
	static int vertexFormat(VertexFormatElement element) {
		int n = element.count();
		boolean normalized = element.usage() == VertexFormatElement.Usage.NORMAL || element.usage() == VertexFormatElement.Usage.COLOR;
		return switch (element.type()) {
			case FLOAT -> pick(n, 28, 29, 30, 31);
			case UBYTE -> normalized ? pick(n, 47, 7, 8, 9) : pick(n, 45, 1, 2, 3);
			case BYTE -> normalized ? pick(n, 48, 10, 11, 12) : pick(n, 46, 4, 5, 6);
			case USHORT -> normalized ? pick(n, 51, 19, 20, 21) : pick(n, 49, 13, 14, 15);
			case SHORT -> normalized ? pick(n, 52, 22, 23, 24) : pick(n, 50, 16, 17, 18);
			case UINT -> pick(n, 36, 37, 38, 39);
			case INT -> pick(n, 32, 33, 34, 35);
		};
	}

	private static int pick(int n, int one, int two, int three, int four) {
		return switch (n) {
			case 1 -> one;
			case 2 -> two;
			case 3 -> three;
			case 4 -> four;
			default -> throw new IllegalArgumentException("Vertex element with " + n + " components");
		};
	}
}
