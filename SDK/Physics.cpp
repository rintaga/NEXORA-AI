#include "Physics.h"

void Physics::Integrate(PhysicsBody& body, const Vec3& force, float dt) {
    if (body.mass <= 0.0f) return;
    body.velocity += force * (dt / body.mass);
    body.position += body.velocity * dt;
}
