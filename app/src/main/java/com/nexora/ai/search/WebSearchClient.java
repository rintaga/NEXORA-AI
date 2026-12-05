package com.nexora.ai.search;

import android.os.Handler;
import android.os.Looper;

import com.nexora.ai.model.SearchResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

public class WebSearchClient {
    public interface SearchCallback {
        void onSuccess(List<SearchResult> results);
        void onFailure(String reason);
    }

    private final ExecutorService executor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public WebSearchClient(ExecutorService executor) {
        this.executor = executor;
    }

    public void search(String query, String endpointUrl, String searchApiKey, SearchCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                List<SearchResult> results = new ArrayList<>();
                if (endpointUrl != null && !endpointUrl.trim().isEmpty()) {
                    // Tavily / Custom NEXORA Backend Proxy POST JSON
                    URL url = new URL(endpointUrl.trim());
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json");
                    if (searchApiKey != null && !searchApiKey.isEmpty()) {
                        conn.setRequestProperty("Authorization", "Bearer " + searchApiKey);
                    }
                    JSONObject payload = new JSONObject();
                    payload.put("query", query);
                    payload.put("api_key", searchApiKey == null ? "" : searchApiKey);
                    payload.put("max_results", 5);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                    }
                    int code = conn.getResponseCode();
                    if (code >= 400) {
                        mainHandler.post(() -> callback.onFailure("Search API HTTP " + code));
                        return;
                    }
                    String body = readAll(conn);
                    JSONObject obj = new JSONObject(body);
                    JSONArray arr = obj.optJSONArray("results");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject r = arr.getJSONObject(i);
                            results.add(new SearchResult(
                                    r.optString("title", "Hasil"),
                                    r.optString("url", ""),
                                    r.optString("content", r.optString("snippet", ""))));
                        }
                    }
                } else {
                    // Fallback: DuckDuckGo Instant Answer API (free, no key)
                    String encoded = URLEncoder.encode(query, "UTF-8");
                    URL url = new URL("https://api.duckduckgo.com/?q=" + encoded + "&format=json&no_html=1");
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(15000);
                    String body = readAll(conn);
                    JSONObject obj = new JSONObject(body);
                    String abs = obj.optString("AbstractText", "");
                    String absUrl = obj.optString("AbstractURL", "");
                    if (!abs.isEmpty()) {
                        results.add(new SearchResult(obj.optString("Heading", query), absUrl, abs));
                    }
                    JSONArray topics = obj.optJSONArray("RelatedTopics");
                    if (topics != null) {
                        for (int i = 0; i < Math.min(topics.length(), 4); i++) {
                            JSONObject t = topics.optJSONObject(i);
                            if (t != null && t.has("Text")) {
                                results.add(new SearchResult("Referensi", t.optString("FirstURL", ""), t.optString("Text", "")));
                            }
                        }
                    }
                }
                mainHandler.post(() -> callback.onSuccess(results));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onFailure(e.getMessage() != null ? e.getMessage() : "Gagal mencari internet"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private String readAll(HttpURLConnection conn) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }
}
