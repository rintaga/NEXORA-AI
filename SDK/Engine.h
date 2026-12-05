#pragma once

#include "Vehicle.h"
#include "Renderer.h"
#include "Camera.h"
#include "World.h"

class Engine {
public:
    void Start();
    void Update(float dt);
    Vehicle* GetVehicle();

private:
    bool started_ = false;
    Vehicle vehicle_{};
    Renderer renderer_{};
    Camera camera_{};
    World world_{};
};
