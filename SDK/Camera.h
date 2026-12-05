#pragma once

#include "Math.h"

class Camera {
public:
    void SetAspect(float aspect);
    void Follow(const Vec3& target, float heading, float dt);
    const Vec3& Position() const;
    Mat4 ViewProjection() const;

private:
    Vec3 position_{0.0f, 3.0f, -7.0f};
    Vec3 target_{};
    float heading_ = 0.0f;
    float aspect_ = 16.0f / 9.0f;
};
