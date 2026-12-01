#version 150

// 1.21-1.21.1 flavour: plain uniforms; the legacy post chain only resolves
// program names in the minecraft namespace, hence the file's home and prefix.

uniform sampler2D DiffuseSampler;

uniform float Saturation;
uniform float Contrast;
uniform float Brightness;
uniform float Hue;

in vec2 texCoord;
out vec4 fragColor;

vec3 rotateHue(vec3 color, float degrees) {
    float angle = radians(degrees);
    float cosAngle = cos(angle);
    float sinAngle = sin(angle);
    const vec3 axis = vec3(1.0 / sqrt(3.0));
    return color * cosAngle + cross(axis, color) * sinAngle + axis * dot(axis, color) * (1.0 - cosAngle);
}

void main() {
    vec4 inTexel = texture(DiffuseSampler, texCoord);

    vec3 outColor = inTexel.rgb * Brightness;
    outColor = ((outColor - 0.5) * Contrast) + 0.5;

    vec3 luma = vec3(dot(outColor, vec3(0.3, 0.59, 0.11)));
    outColor = mix(luma, outColor, Saturation);

    outColor = rotateHue(outColor, Hue);

    fragColor = vec4(outColor, inTexel.a);
}
