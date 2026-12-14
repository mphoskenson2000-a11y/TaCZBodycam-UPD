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

    // Точная компенсация масштаба по углам экрана (без черных полос)
    vec2 corner = vec2(aspect, 1.0);
    float maxR2 = dot(corner, corner);
    float maxR4 = maxR2 * maxR2;
    float zoom = 1.0 + k * maxR2 + (k * 0.25) * maxR4;

    float r2 = dot(centered, centered);
    float r4 = r2 * r2;
    float f = 1.0 + k * r2 + (k * 0.25) * r4;

    vec2 distorted = (centered * f) / zoom;
    distorted.x /= aspect;

    return distorted * 0.5 + 0.5;
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 baseUV = clamp(barrelDistort(texCoord, Distortion), 0.001, 0.999);

    vec2 fromCenter = texCoord - 0.5;
    float distSq = dot(fromCenter, fromCenter);

    // Хроматическая аберрация по краям линзы
    vec2 caOffset = fromCenter * distSq * ChromaticAberration * 10.0;
    float r = texture(DiffuseSampler, clamp(baseUV + caOffset, 0.001, 0.999)).r;
    float g = texture(DiffuseSampler, baseUV).g;
    float b = texture(DiffuseSampler, clamp(baseUV - caOffset, 0.001, 0.999)).b;

    vec3 color = vec3(r, g, b);

    // Зерно матрицы (ISO)
    float grain = (hash(texCoord * OutSize + fract(Time) * 100.0) - 0.5) * 0.022;
    color += grain;

    // Мягкая оптическая виньетка по углам
    float vignette = smoothstep(1.15, 0.35, length(fromCenter * vec2(1.2, 1.0)));
    color *= mix(1.0 - VignetteStrength, 1.0, vignette);

    // Контраст экшн-камеры
    color = mix(color, smoothstep(0.02, 0.98, color), 0.16);

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
