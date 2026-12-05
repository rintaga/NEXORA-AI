package com.nexora.ai.ai;

public interface StreamCallback {
    void onToken(String deltaText);
    void onComplete(String fullText);
    void onError(String errorMessage);
}
