#include "Math.h"
#include <math.h>

Mat4 Mat4::Perspective(float fovY, float aspect, float nearPlane, float farPlane) {
    Mat4 r{};
    const float f = 1.0f / tanf(fovY * 0.5f);
    const float inv = 1.0f / (nearPlane - farPlane);
    r.m[0] = f / aspect;
    r.m[5] = f;
    r.m[10] = (farPlane + nearPlane) * inv;
    r.m[11] = -1.0f;
    r.m[14] = (2.0f * farPlane * nearPlane) * inv;
    return r;
}
