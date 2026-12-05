#include "World.h"

void World::Reset() {
    spawn_ = {};
}

void World::Update(float dt) {
    (void)dt;
}

const Vec3& World::SpawnPoint() const { return spawn_; }
