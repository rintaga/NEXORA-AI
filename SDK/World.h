#pragma once

#include "Math.h"

class World {
public:
    void Reset();
    void Update(float dt);
    const Vec3& SpawnPoint() const;

private:
    Vec3 spawn_{0.0f, 0.0f, 0.0f};
};
