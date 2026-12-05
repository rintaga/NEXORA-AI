#pragma once

#include <GLES3/gl3.h>
#include "Math.h"

class Renderer {
public:
    bool Initialize();
    void Resize(int width, int height);
    void BeginFrame();
    void EndFrame();
    bool Ready() const;

private:
    bool ready_ = false;
    int width_ = 0;
    int height_ = 0;
};
