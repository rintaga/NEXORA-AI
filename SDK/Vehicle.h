#pragma once

#include "Math.h"

struct VehicleInput {
    float throttle = 0.0f;
    float brake = 0.0f;
    float steering = 0.0f;
    bool handbrake = false;
};

class Vehicle {
public:
    void Reset();
    void Update(float dt, const VehicleInput& input);

    const Vec3& Position() const;
    float Heading() const;
    float Speed() const;

private:
    Vec3 position_{};
    float heading_ = 0.0f;
    float speed_ = 0.0f;
    float steer_ = 0.0f;
};
