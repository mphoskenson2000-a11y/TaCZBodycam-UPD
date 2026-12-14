package com.mphoskenson.taczbodycam.physics;

public class SpringDamper {
    private float value;
    private float velocity;
    private float target;

    private final float stiffness; // Жесткость пружины (скорость отклика)
    private final float damping;   // Демпфирование (плавность затухания)

    public SpringDamper(float stiffness, float damping) {
        this.stiffness = stiffness;
        this.damping = damping;
    }

    public void setTarget(float target) {
        this.target = target;
    }

    public void addImpulse(float impulse) {
        this.velocity += impulse;
    }

    public void update(float dt) {
        // Ограничиваем шаг времени при просадках FPS, чтобы физика не взрывалась
        float clampedDt = Math.min(dt, 0.05f);
        int subSteps = 2;
        float subDt = clampedDt / subSteps;

        for (int i = 0; i < subSteps; i++) {
            float force = (target - value) * stiffness;
            float dampForce = -velocity * damping;
            velocity += (force + dampForce) * subDt;
            value += velocity * subDt;
        }
    }

    public float getValue() {
        return value;
    }
}
