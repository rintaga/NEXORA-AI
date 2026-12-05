#pragma once

#include <math.h>

struct Vec3 {
    float x;
    float y;
    float z;

    Vec3() : x(0.0f), y(0.0f), z(0.0f) {}
    Vec3(float X, float Y, float Z) : x(X), y(Y), z(Z) {}

    Vec3 operator+(const Vec3& v) const {
        return Vec3(x + v.x, y + v.y, z + v.z);
    }

    Vec3 operator-(const Vec3& v) const {
        return Vec3(x - v.x, y - v.y, z - v.z);
    }

    Vec3 operator*(float s) const {
        return Vec3(x * s, y * s, z * s);
    }

    Vec3& operator+=(const Vec3& v) {
        x += v.x;
        y += v.y;
        z += v.z;
        return *this;
    }
};

struct Mat4 {
    float m[16];

    Mat4() {
        for (int i = 0; i < 16; ++i)
            m[i] = 0.0f;
    }

    static Mat4 Identity() {
        Mat4 r;
        r.m[0] = 1.0f;
        r.m[5] = 1.0f;
        r.m[10] = 1.0f;
        r.m[15] = 1.0f;
        return r;
    }

    static Mat4 Perspective(float fovY, float aspect, float nearPlane, float farPlane) {
        Mat4 r;
        const float f = 1.0f / tanf(fovY * 0.5f);
        const float inv = 1.0f / (nearPlane - farPlane);

        r.m[0] = f / aspect;
        r.m[5] = f;
        r.m[10] = (farPlane + nearPlane) * inv;
        r.m[11] = -1.0f;
        r.m[14] = (2.0f * farPlane * nearPlane) * inv;

        return r;
    }

    static Mat4 Translation(const Vec3& p) {
        Mat4 r = Identity();
        r.m[12] = p.x;
        r.m[13] = p.y;
        r.m[14] = p.z;
        return r;
    }

    static Mat4 RotationY(float radians) {
        Mat4 r = Identity();
        const float c = cosf(radians);
        const float s = sinf(radians);

        r.m[0] = c;
        r.m[2] = s;
        r.m[8] = -s;
        r.m[10] = c;

        return r;
    }

    static Mat4 Multiply(const Mat4& a, const Mat4& b) {
        Mat4 r;

        for (int row = 0; row < 4; ++row) {
            for (int col = 0; col < 4; ++col) {
                for (int k = 0; k < 4; ++k)
                    r.m[row * 4 + col] += a.m[row * 4 + k] * b.m[k * 4 + col];
            }
        }

        return r;
    }
};
