package com.nexora.ai;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.nexora.ai.ai.AiClient;
import com.nexora.ai.ai.ModelConfig;
import com.nexora.ai.ai.StreamCallback;
import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.files.FileProcessor;
import com.nexora.ai.model.ChatMessage;
import com.nexora.ai.model.FileAttachment;
import com.nexora.ai.security.KeystoreManager;
import com.nexora.ai.ui.MarkdownWebViewDialog;

import org.json.JSONObject;

import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CodeAssistantActivity extends AppCompatActivity {
    private static final String[] LANGS = {"Java", "JavaScript", "Kotlin", "C++", "Python", "Android XML/Gradle"};
    private static final String[] TASKS = {
            "Analisis Source Code", "Debugging & Cari Bug", "Perbaiki Error",
            "Buat Kode Baru", "Jelaskan Cara Kerja", "Bantuan Proyek Android"
    };

    private Spinner spinnerLang, spinnerTask;
    private EditText etCodeInput;
    private WebView webView;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private NexoraRepository repo;
    private KeystoreManager keystore;
    private AiClient aiClient;

    private final ActivityResultLauncher<String[]> codeFilePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                executor.execute(() -> {
                    try {
                        FileAttachment att = FileProcessor.processUri(this, uri);
                        runOnUiThread(() -> etCodeInput.setText(att.extractedText));
                    } catch (Exception e) {
                        runOnUiThread(() -> Toast.makeText(this, "Gagal membaca file", Toast.LENGTH_SHORT).show());
                    }
                });
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_code_assistant);

        repo = new NexoraRepository(this);
        keystore = new KeystoreManager(this);
        aiClient = new AiClient(executor);

        spinnerLang = findViewById(R.id.spinner_code_lang);
        spinnerTask = findViewById(R.id.spinner_code_task);
        etCodeInput = findViewById(R.id.et_code_input);
        webView = findViewById(R.id.webview_code_output);

        spinnerLang.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, LANGS));
        spinnerTask.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, TASKS));

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(false);
        webView.addJavascriptInterface(new MarkdownWebViewDialog.NexoraJsBridge(this), "NexoraBridge");
        webView.setWebViewClient(new WebViewClient());
        webView.loadUrl("file:///android_asset/web/chat_renderer.html");

        findViewById(R.id.btn_load_code_file).setOnClickListener(v ->
                codeFilePicker.launch(new String[]{"text/*", "application/json", "application/xml", "application/octet-stream"}));

        findViewById(R.id.btn_run_code_assistant).setOnClickListener(v -> runAssistant());
    }

    private void runAssistant() {
        String code = etCodeInput.getText().toString().trim();
        if (code.isEmpty()) {
            Toast.makeText(this, "Masukkan source code atau deskripsi terlebih dahulu", Toast.LENGTH_SHORT).show();
            return;
        }
        String apiKey = keystore.getSecret(ModelConfig.KEY_API_KEY);
        if (apiKey.isEmpty()) {
            Toast.makeText(this, R.string.api_key_missing, Toast.LENGTH_LONG).show();
            return;
        }

        String lang = LANGS[spinnerLang.getSelectedItemPosition()];
        String task = TASKS[spinnerTask.getSelectedItemPosition()];
        ModelConfig cfg = ModelConfig.load(repo);
        cfg.streamingEnabled = false;

        renderHtml("Memproses **" + task + "** (" + lang + ")...");

        String sys = "Anda adalah Senior Software & Android Engineer. Berikan solusi terstruktur, kode bersih, dan penjelasan singkat dalam bahasa Indonesia.";
        String prompt = "Tugas: " + task + "\nBahasa: " + lang + "\n\nInput:\n```\n" + code + "\n```";

        aiClient.sendChat(cfg, apiKey, sys, Collections.singletonList(new ChatMessage(0, "user", prompt)), null,
                new StreamCallback() {
                    @Override public void onToken(String deltaText) {}
                    @Override public void onComplete(String fullText) { renderHtml(fullText); }
                    @Override public void onError(String errorMessage) { renderHtml("**Error:** " + errorMessage); }
                });
    }

    private void renderHtml(String markdown) {
        String quoted = JSONObject.quote(markdown == null ? "" : markdown);
        webView.evaluateJavascript("window.renderNexoraContent(" + quoted + ");", null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        webView.destroy();
        executor.shutdownNow();
    }
}
