#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform WashizuConfig {
    vec4 BloodTint;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float Desaturation = BloodTint.x;
    float Shock = BloodTint.y;
    vec4 source = texture(InSampler, texCoord);
    float luminance = dot(source.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 coldGray = luminance * vec3(0.91, 0.97, 1.05);
    vec3 result = mix(source.rgb, coldGray, Desaturation * (1.0 - Shock * 0.6));
    vec3 red = result * vec3(1.03, 0.61, 0.66) + vec3(0.16, 0.008, 0.018);
    fragColor = vec4(mix(result, red, Shock), 1.0);
}
