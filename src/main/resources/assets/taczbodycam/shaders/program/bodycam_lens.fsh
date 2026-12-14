#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Distortion;
uniform float ChromaticAberration;
uniform float VignetteStrength;
uniform float Time;

in vec2 texCoord;
out vec4 fragColor;

vec2 barrelDistort(vec2 uv, float k) {
    vec2 centered = uv * 2.0 - 1.0;
    float aspect = OutSize.x / OutSize.y;
    centered.x *= aspect;

    float r2 = dot(centered, centered);
    float r4 = r2 * r2;
    float f = 1.0 + k * r2 + (k * 0.35) * r4;

    // Компенсация масштаба, чтобы углы не уходили в черноту
    float zoom = 1.0 + k * 0.65;
    vec2 distorted = (centered * f) / zoom;
    distorted.x /= aspect;

    return distorted * 0.5 + 0.5;
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 baseUV = barrelDistort(texCoord, Distortion);

    if (baseUV.x < 0.0 || baseUV.x > 1.0 || baseUV.y < 0.0 || baseUV.y > 1.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    vec2 fromCenter = texCoord - 0.5;
    float distSq = dot(fromCenter, fromCenter);

    // Хроматическая аберрация усиливается к краям линзы
    vec2 caOffset = fromCenter * distSq * ChromaticAberration * 8.0;
    float r = texture(DiffuseSampler, clamp(baseUV + caOffset, 0.001, 0.999)).r;
    float g = texture(DiffuseSampler, clamp(baseUV, 0.001, 0.999)).g;
    float b = texture(DiffuseSampler, clamp(baseUV - caOffset, 0.001, 0.999)).b;

    vec3 color = vec3(r, g, b);

    // Легкий шум сенсора камеры (ISO grain)
    float grain = (hash(texCoord * OutSize + fract(Time) * 100.0) - 0.5) * 0.025;
    color += grain;

    // Виньетка объектива
    float vignette = smoothstep(0.95, 0.25, length(fromCenter * vec2(1.15, 1.0)));
    color *= mix(1.0 - VignetteStrength, 1.0, vignette);

    // Легкий холодный контраст экшн-камеры
    color = mix(color, smoothstep(0.02, 0.98, color), 0.18);

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
