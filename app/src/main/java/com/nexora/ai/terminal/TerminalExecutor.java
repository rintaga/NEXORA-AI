package com.nexora.ai.terminal;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public class TerminalExecutor {
    private static final int MAX_LOG_CHARS = 12000;
    private static final String TERMUX_BRIDGE_URL = "http://127.0.0.1:8788/exec";

    public static File getWorkspaceDir(Context context) {
        File dir = new File(context.getFilesDir(), "workspace");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static String execute(Context context, String cmd, boolean useTermuxBridge) {
        return useTermuxBridge ? execViaTermuxBridge(cmd) : execLocalShell(getWorkspaceDir(context), cmd);
    }

    public static String execLocalShell(File workspaceDir, String cmd) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", cmd);
            pb.directory(workspaceDir);
            pb.redirectErrorStream(true);
            process = pb.start();

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (sb.length() < MAX_LOG_CHARS) {
                        sb.append(line).append('\n');
                    }
                }
            }
            boolean finished = process.waitFor(15, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                sb.append("[Timeout 15 detik]");
            }
            return sb.length() == 0 ? "(selesai tanpa output)" : sb.toString().trim();
        } catch (Exception e) {
            return "Error shell: " + e.getMessage();
        } finally {
            if (process != null) process.destroy();
        }
    }

    public static String execViaTermuxBridge(String cmd) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(TERMUX_BRIDGE_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");

            JSONObject body = new JSONObject().put("cmd", cmd);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    code >= 400 ? conn.getErrorStream() : conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            JSONObject resp = new JSONObject(sb.toString());
            String out = resp.optString("output", sb.toString());
            if (out.length() > MAX_LOG_CHARS) out = out.substring(0, MAX_LOG_CHARS) + "\n... [terpotong]";
            return out;
        } catch (Exception e) {
            return "Gagal terhubung ke Termux Bridge (127.0.0.1:8788). Pastikan 'node backend/termux_bridge.js' aktif di Termux.\nDetail: " + e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
