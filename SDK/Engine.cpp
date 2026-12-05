#include "Engine.h"

void Engine::Start() {
    if (started_) return;
    world_.Reset();
    vehicle_.Reset();
    renderer_.Initialize();
    started_ = true;
}

void Engine::Update(float dt) {
    if (!started_) Start();
    world_.Update(dt);

    VehicleInput input;
    input.throttle = 1.0f;
    vehicle_.Update(dt, input);
    camera_.Follow(vehicle_.Position(), vehicle_.Heading(), dt);
}

Vehicle* Engine::GetVehicle() {
    return &vehicle_;
}
