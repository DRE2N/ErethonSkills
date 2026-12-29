#version 330
#extension GL_ARB_separate_shader_objects : require

// Minecraft 26.4's entity_sobel.fsh, plus the faint outline: dark grey becomes white and mostly transparent.
// QuestsXL uses it for NPCs that a player should talk to.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const vec3 FAINT = vec3(85.0 / 255.0);
// The blur afterwards adds up to 2.5 times as much.
const float FAINT_ALPHA = 0.16;

bool isFaint(vec4 color) {
    return color.a > 0.0 && all(lessThan(abs(color.rgb - FAINT), vec3(1.0 / 255.0)));
}

void main(){
    vec2 oneTexel = 1.0 / InSize;

    vec4 center = texture(InSampler, texCoord);
    vec4 left = texture(InSampler, texCoord - vec2(oneTexel.x, 0.0));
    vec4 right = texture(InSampler, texCoord + vec2(oneTexel.x, 0.0));
    vec4 up = texture(InSampler, texCoord - vec2(0.0, oneTexel.y));
    vec4 down = texture(InSampler, texCoord + vec2(0.0, oneTexel.y));
    float leftDiff  = abs(center.a - left.a);
    float rightDiff = abs(center.a - right.a);
    float upDiff    = abs(center.a - up.a);
    float downDiff  = abs(center.a - down.a);
    float total = clamp(leftDiff + rightDiff + upDiff + downDiff, 0.0, 1.0);
    vec3 outColor = center.rgb * center.a + left.rgb * left.a + right.rgb * right.a + up.rgb * up.a + down.rgb * down.a;
    if (isFaint(center) || isFaint(left) || isFaint(right) || isFaint(up) || isFaint(down)) {
        outColor /= FAINT;
        total *= FAINT_ALPHA;
    }
    fragColor = vec4(outColor * 0.2, total);
}
