#include "Camera.h"
#include <math.h>

void Camera::SetAspect(float aspect) {
    if (aspect > 0.0f)
        aspect_ = aspect;
}

void Camera::Follow(const Vec3& target, float heading, float dt) {
    target_ = target;
    heading_ = heading;

    const Vec3 desired(
        target.x - sinf(heading) * 7.0f,
        target.y + 3.0f,
        target.z - cosf(heading) * 7.0f
    );

    const float alpha = 1.0f - expf(-6.0f * dt);
    position_ += (desired - position_) * alpha;
}

const Vec3& Camera::Position() const {
    return position_;
}

Mat4 Camera::ViewProjection() const {
    Mat4 r;
    const float f = 1.0f / tanf(1.0471976f * 0.5f);
    const float inv = 1.0f / (0.1f - 1000.0f);

    r.m[0] = f / aspect_;
    r.m[5] = f;
    r.m[10] = (1000.0f + 0.1f) * inv;
    r.m[11] = -1.0f;
    r.m[14] = (2.0f * 1000.0f * 0.1f) * inv;

    return r;
}
