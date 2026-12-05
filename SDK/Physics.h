#pragma once

#include "Math.h"

struct PhysicsBody {
    Vec3 position{};
    Vec3 velocity{};
    float mass = 1200.0f;
};

class Physics {
public:
    static void Integrate(PhysicsBody& body, const Vec3& force, float dt);
};
