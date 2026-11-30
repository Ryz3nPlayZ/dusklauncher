#version 120

uniform sampler2D MainSampler;
uniform float saturation;
uniform float contrast;
uniform float brightness;
uniform float hue;

varying vec2 texCoord;

// rotation about the grey axis (Rodrigues), angle in degrees
vec3 shiftHue(vec3 c, float degrees) {
    float a = radians(degrees);
    vec3 k = vec3(0.57735027);
    return c * cos(a) + cross(k, c) * sin(a) + k * dot(k, c) * (1.0 - cos(a));
}

void main() {
    vec3 c = texture2D(MainSampler, texCoord).rgb * brightness;
    c = (c - 0.5) * contrast + 0.5;
    c = mix(vec3(dot(c, vec3(0.3, 0.59, 0.11))), c, saturation);
    gl_FragColor = vec4(shiftHue(c, hue), 1.0);
}
