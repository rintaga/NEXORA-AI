package com.nexora.ai.github;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GitHubRepoClient {
    public static class RepoInfo {
        public String owner;
        public String repo;
        public String branch;
        public List<String> codeFiles = new ArrayList<>();
    }

    public interface TreeCallback {
        void onSuccess(RepoInfo info);
        void onError(String message);
    }

    public interface FilesCallback {
        void onSuccess(String combinedContent);
        void onError(String message);
    }

    private static final Pattern GH_URL_PATTERN =
            Pattern.compile("github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:/tree/([^/?#]+))?");

    private static final Set<String> ALLOWED_EXT = new HashSet<>(Arrays.asList(
            ".h", ".hpp", ".hh", ".c", ".cpp", ".cc", ".cxx",
            ".java", ".kt", ".js", ".ts", ".py", ".mk", ".gradle",
            ".xml", ".json", ".md", ".txt", ".sh", ".yml", ".yaml"
    ));

    private static final int MAX_TOTAL_CHARS = 32000;

    private final ExecutorService executor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public GitHubRepoClient(ExecutorService executor) {
        this.executor = executor;
    }

    public void fetchRepoTree(String repoUrl, TreeCallback callback) {
        executor.execute(() -> {
            try {
                Matcher m = GH_URL_PATTERN.matcher(repoUrl == null ? "" : repoUrl.trim());
                if (!m.find()) {
                    mainHandler.post(() -> callback.onError("URL GitHub tidak valid. Contoh: https://github.com/owner/repo"));
                    return;
                }
                String owner = m.group(1);
                String repo = m.group(2).replaceAll("\\.git$", "");
                String branch = m.group(3);

                if (branch == null || branch.isEmpty()) {
                    JSONObject meta = new JSONObject(httpGet("https://api.github.com/repos/" + owner + "/" + repo));
                    branch = meta.optString("default_branch", "main");
                }

                String treeUrl = "https://api.github.com/repos/" + owner + "/" + repo + "/git/trees/" + branch + "?recursive=1";
                JSONObject treeObj = new JSONObject(httpGet(treeUrl));
                JSONArray treeArr = treeObj.optJSONArray("tree");

                RepoInfo info = new RepoInfo();
                info.owner = owner;
                info.repo = repo;
                info.branch = branch;

                if (treeArr != null) {
                    for (int i = 0; i < treeArr.length(); i++) {
                        JSONObject item = treeArr.getJSONObject(i);
                        if (!"blob".equals(item.optString("type"))) continue;
                        String path = item.optString("path", "");
                        if (isCodeOrHeader(path)) {
                            info.codeFiles.add(path);
                        }
                    }
                }
                mainHandler.post(() -> callback.onSuccess(info));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Gagal mengambil repo GitHub";
                mainHandler.post(() -> callback.onError(msg));
            }
        });
    }

    public void fetchSelectedFiles(RepoInfo info, List<String> selectedPaths, FilesCallback callback) {
        executor.execute(() -> {
            try {
                StringBuilder sb = new StringBuilder();
                sb.append("Repo GitHub: https://github.com/").append(info.owner).append("/").append(info.repo)
                  .append(" (branch: ").append(info.branch).append(")\n\n");

                for (String path : selectedPaths) {
                    if (sb.length() >= MAX_TOTAL_CHARS) {
                        sb.append("\n... [batas aman RAM 2 GB tercapai, file lain dilewati]");
                        break;
                    }
                    String rawUrl = "https://raw.githubusercontent.com/" + info.owner + "/" + info.repo + "/" + info.branch + "/" + path;
                    String content = httpGet(rawUrl);
                    sb.append("=== ").append(path).append(" ===\n");
                    int remaining = MAX_TOTAL_CHARS - sb.length();
                    if (content.length() > remaining) {
                        sb.append(content, 0, Math.max(0, remaining)).append("\n... [terpotong]\n\n");
                    } else {
                        sb.append(content).append("\n\n");
                    }
                }
                String result = sb.toString();
                mainHandler.post(() -> callback.onSuccess(result));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Gagal mengunduh file dari GitHub";
                mainHandler.post(() -> callback.onError(msg));
            }
        });
    }

    private boolean isCodeOrHeader(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith("cmakelists.txt") || lower.endsWith("android.mk") || lower.endsWith("application.mk")) {
            return true;
        }
        int dot = lower.lastIndexOf('.');
        if (dot < 0) return false;
        return ALLOWED_EXT.contains(lower.substring(dot));
    }

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "NEXORA-AI-Android");

            int code = conn.getResponseCode();
            if (code >= 400) {
                throw new IllegalStateException("GitHub HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
