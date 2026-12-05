#include "Renderer.h"

bool Renderer::Initialize() {
    ready_ = glGetString(GL_VERSION) != nullptr;
    return ready_;
}

void Renderer::Resize(int width, int height) {
    width_ = width;
    height_ = height;
    if (width_ > 0 && height_ > 0) glViewport(0, 0, width_, height_);
}

void Renderer::BeginFrame() {
    if (!ready_) return;
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
}

void Renderer::EndFrame() {}

bool Renderer::Ready() const { return ready_; }
