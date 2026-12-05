#include "Vehicle.h"

void Vehicle::Reset() {
    position_ = {};
    heading_ = 0.0f;
    speed_ = 0.0f;
    steer_ = 0.0f;
}

void Vehicle::Update(float dt, const VehicleInput& input) {
    const float engineForce = 28.0f;
    const float brakeForce = 45.0f;
    const float drag = 2.2f;
    const float maxSpeed = 82.0f;

    speed_ += input.throttle * engineForce * dt;
    speed_ -= input.brake * brakeForce * dt;
    speed_ -= speed_ * drag * dt;
    if (input.handbrake) speed_ -= speed_ * 4.0f * dt;

    if (speed_ < 0.0f) speed_ = 0.0f;
    if (speed_ > maxSpeed) speed_ = maxSpeed;

    const float steeringResponse = 4.0f;
    steer_ += (input.steering - steer_) * steeringResponse * dt;
    heading_ += steer_ * (speed_ / maxSpeed) * 1.9f * dt;

    position_.x += std::sin(heading_) * speed_ * dt;
    position_.z += std::cos(heading_) * speed_ * dt;
}

const Vec3& Vehicle::Position() const { return position_; }
float Vehicle::Heading() const { return heading_; }
float Vehicle::Speed() const { return speed_; }
