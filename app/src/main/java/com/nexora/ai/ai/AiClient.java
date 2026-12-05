package com.nexora.ai.ai;

import android.os.Handler;
import android.os.Looper;

import com.nexora.ai.model.ChatMessage;
import com.nexora.ai.model.FileAttachment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;

public class AiClient {
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 45000;

    private final ExecutorService executor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public AiClient(ExecutorService executor) {
        this.executor = executor;
    }

    public void sendChat(
            ModelConfig config,
            String apiKey,
            String systemPrompt,
            List<ChatMessage> history,
            FileAttachment attachment,
            StreamCallback callback) {

        if (apiKey == null || apiKey.trim().isEmpty()) {
            mainHandler.post(() -> callback.onError("API Key kosong. Silakan isi API Key di Pengaturan AI."));
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (ModelConfig.PROVIDER_GEMINI.equals(config.provider)) {
                    conn = executeGeminiRequest(config, apiKey, systemPrompt, history, attachment, callback);
                } else if (ModelConfig.PROVIDER_ANTHROPIC.equals(config.provider)) {
                    conn = executeAnthropicRequest(config, apiKey, systemPrompt, history, attachment, callback);
                } else {
                    conn = executeOpenAiRequest(config, apiKey, systemPrompt, history, attachment, callback);
                }
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mainHandler.post(() -> callback.onError("Gagal menghubungi API AI: " + msg));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private HttpURLConnection executeOpenAiRequest(
            ModelConfig config,
            String apiKey,
            String systemPrompt,
            List<ChatMessage> history,
            FileAttachment attachment,
            StreamCallback callback) throws Exception {

        String base = config.baseUrl.endsWith("/") ? config.baseUrl.substring(0, config.baseUrl.length() - 1) : config.baseUrl;
        URL url = new URL(base + "/chat/completions");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);

        JSONObject body = new JSONObject();
        body.put("model", config.activeModel);
        body.put("stream", config.streamingEnabled);

        JSONArray messages = new JSONArray();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        }

        for (int i = 0; i < history.size(); i++) {
            ChatMessage m = history.get(i);
            boolean isLastUser = (i == history.size() - 1) && "user".equals(m.role) && attachment != null;
            if (isLastUser && attachment.isImage && attachment.base64Data != null) {
                JSONArray contentArr = new JSONArray();
                contentArr.put(new JSONObject().put("type", "text").put("text", m.content));
                JSONObject imgObj = new JSONObject().put("url", "data:" + attachment.mimeType + ";base64," + attachment.base64Data);
                contentArr.put(new JSONObject().put("type", "image_url").put("image_url", imgObj));
                messages.put(new JSONObject().put("role", "user").put("content", contentArr));
            } else {
                messages.put(new JSONObject().put("role", m.role).put("content", m.content));
            }
        }
        body.put("messages", messages);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }

        int status = conn.getResponseCode();
        if (status >= 400) {
            String err = readStream(conn.getErrorStream());
            mainHandler.post(() -> callback.onError("HTTP " + status + ": " + err));
            return conn;
        }

        if (config.streamingEnabled) {
            StringBuilder full = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if ("[DONE]".equals(data)) break;
                    try {
                        JSONObject obj = new JSONObject(data);
                        JSONArray choices = obj.optJSONArray("choices");
                        if (choices != null && choices.length() > 0) {
                            JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                            if (delta != null && delta.has("content")) {
                                String token = delta.optString("content", "");
                                if (!token.isEmpty()) {
                                    full.append(token);
                                    mainHandler.post(() -> callback.onToken(token));
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
            String result = full.toString();
            mainHandler.post(() -> callback.onComplete(result));
        } else {
            String resp = readStream(conn.getInputStream());
            JSONObject obj = new JSONObject(resp);
            String text = obj.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content");
            mainHandler.post(() -> callback.onComplete(text));
        }
        return conn;
    }

    private HttpURLConnection executeGeminiRequest(
            ModelConfig config,
            String apiKey,
            String systemPrompt,
            List<ChatMessage> history,
            FileAttachment attachment,
            StreamCallback callback) throws Exception {

        String base = config.baseUrl.endsWith("/") ? config.baseUrl.substring(0, config.baseUrl.length() - 1) : config.baseUrl;
        String endpoint = config.streamingEnabled
                ? base + "/models/" + config.activeModel + ":streamGenerateContent?alt=sse&key=" + apiKey
                : base + "/models/" + config.activeModel + ":generateContent?key=" + apiKey;

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");

        JSONObject body = new JSONObject();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            body.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", systemPrompt))));
        }

        JSONArray contents = new JSONArray();
        for (int i = 0; i < history.size(); i++) {
            ChatMessage m = history.get(i);
            String role = "assistant".equals(m.role) ? "model" : "user";
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", m.content));

            boolean isLastUser = (i == history.size() - 1) && "user".equals(m.role) && attachment != null;
            if (isLastUser && (attachment.isImage || attachment.isPdf) && attachment.base64Data != null) {
                JSONObject inlineData = new JSONObject()
                        .put("mimeType", attachment.mimeType)
                        .put("data", attachment.base64Data);
                parts.put(new JSONObject().put("inlineData", inlineData));
            }
            contents.put(new JSONObject().put("role", role).put("parts", parts));
        }
        body.put("contents", contents);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }

        int status = conn.getResponseCode();
        if (status >= 400) {
            String err = readStream(conn.getErrorStream());
            mainHandler.post(() -> callback.onError("Gemini HTTP " + status + ": " + err));
            return conn;
        }

        if (config.streamingEnabled) {
            StringBuilder full = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    try {
                        JSONObject obj = new JSONObject(data);
                        JSONArray candidates = obj.optJSONArray("candidates");
                        if (candidates != null && candidates.length() > 0) {
                            JSONArray parts = candidates.getJSONObject(0)
                                    .getJSONObject("content").optJSONArray("parts");
                            if (parts != null && parts.length() > 0) {
                                String token = parts.getJSONObject(0).optString("text", "");
                                if (!token.isEmpty()) {
                                    full.append(token);
                                    mainHandler.post(() -> callback.onToken(token));
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
            String result = full.toString();
            mainHandler.post(() -> callback.onComplete(result));
        } else {
            String resp = readStream(conn.getInputStream());
            JSONObject obj = new JSONObject(resp);
            String text = obj.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text");
            mainHandler.post(() -> callback.onComplete(text));
        }
        return conn;
    }

    private HttpURLConnection executeAnthropicRequest(
            ModelConfig config,
            String apiKey,
            String systemPrompt,
            List<ChatMessage> history,
            FileAttachment attachment,
            StreamCallback callback) throws Exception {

        String base = config.baseUrl.endsWith("/") ? config.baseUrl.substring(0, config.baseUrl.length() - 1) : config.baseUrl;
        HttpURLConnection conn = (HttpURLConnection) new URL(base + "/messages").openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("x-api-key", apiKey);
        conn.setRequestProperty("anthropic-version", "2023-06-01");

        JSONObject body = new JSONObject();
        body.put("model", config.activeModel);
        body.put("max_tokens", 2048);
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            body.put("system", systemPrompt);
        }

        JSONArray messages = new JSONArray();
        for (ChatMessage m : history) {
            if ("system".equals(m.role)) continue;
            messages.put(new JSONObject().put("role", m.role).put("content", m.content));
        }
        body.put("messages", messages);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }

        int status = conn.getResponseCode();
        if (status >= 400) {
            String err = readStream(conn.getErrorStream());
            mainHandler.post(() -> callback.onError("Anthropic HTTP " + status + ": " + err));
            return conn;
        }
        String resp = readStream(conn.getInputStream());
        JSONObject obj = new JSONObject(resp);
        String text = obj.getJSONArray("content").getJSONObject(0).getString("text");
        mainHandler.post(() -> callback.onComplete(text));
        return conn;
    }

    private String readStream(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('
');
            }
        }
        return sb.toString();
    }
}
