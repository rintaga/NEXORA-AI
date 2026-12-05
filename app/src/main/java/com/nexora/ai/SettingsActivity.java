package com.nexora.ai;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.nexora.ai.ai.ModelConfig;
import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.security.KeystoreManager;

public class SettingsActivity extends AppCompatActivity {
    private static final String[] PROVIDERS = {
            ModelConfig.PROVIDER_OPENAI,
            ModelConfig.PROVIDER_GEMINI,
            ModelConfig.PROVIDER_ANTHROPIC
    };
    private static final String[] VOICE_LANGS = {"id-ID", "en-US", "en-GB", "ja-JP"};

    private NexoraRepository repo;
    private KeystoreManager keystore;

    private Spinner spinnerProvider, spinnerVoiceLang;
    private EditText etBaseUrl, etModels, etApiKey, etSearchUrl, etSearchKey;
    private SwitchMaterial switchAutoTts, switchStreaming, switchAutoTerminal, switchUseTermuxBridge;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        repo = new NexoraRepository(this);
        keystore = new KeystoreManager(this);

        spinnerProvider = findViewById(R.id.spinner_provider);
        spinnerVoiceLang = findViewById(R.id.spinner_voice_lang);
        etBaseUrl = findViewById(R.id.et_base_url);
        etModels = findViewById(R.id.et_models);
        etApiKey = findViewById(R.id.et_api_key);
        etSearchUrl = findViewById(R.id.et_search_url);
        etSearchKey = findViewById(R.id.et_search_key);
        switchAutoTts = findViewById(R.id.switch_auto_tts);
        switchStreaming = findViewById(R.id.switch_streaming);
        switchAutoTerminal = findViewById(R.id.switch_auto_terminal);
        switchUseTermuxBridge = findViewById(R.id.switch_use_termux_bridge);

        spinnerProvider.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, PROVIDERS));
        spinnerVoiceLang.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, VOICE_LANGS));

        loadCurrentValues();

        spinnerProvider.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                String p = PROVIDERS[pos];
                if (ModelConfig.PROVIDER_GEMINI.equals(p) && etBaseUrl.getText().toString().contains("openai")) {
                    etBaseUrl.setText("https://generativelanguage.googleapis.com/v1beta");
                } else if (ModelConfig.PROVIDER_ANTHROPIC.equals(p) && etBaseUrl.getText().toString().contains("openai")) {
                    etBaseUrl.setText("https://api.anthropic.com/v1");
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        findViewById(R.id.btn_save_settings).setOnClickListener(v -> saveAll());
    }

    private void loadCurrentValues() {
        String provider = repo.getSetting("ai_provider", ModelConfig.PROVIDER_OPENAI);
        for (int i = 0; i < PROVIDERS.length; i++) {
            if (PROVIDERS[i].equals(provider)) spinnerProvider.setSelection(i);
        }

        String lang = repo.getSetting("voice_lang", "id-ID");
        for (int i = 0; i < VOICE_LANGS.length; i++) {
            if (VOICE_LANGS[i].equals(lang)) spinnerVoiceLang.setSelection(i);
        }

        etBaseUrl.setText(repo.getSetting("ai_base_url", "https://api.openai.com/v1"));
        etModels.setText(repo.getSetting("ai_models", "gpt-4o-mini, gpt-4o, gemini-2.0-flash"));
        etSearchUrl.setText(repo.getSetting("search_endpoint", ""));
        switchAutoTts.setChecked("true".equals(repo.getSetting("auto_tts", "false")));
        switchStreaming.setChecked("true".equals(repo.getSetting("ai_streaming", "true")));
        switchAutoTerminal.setChecked("true".equals(repo.getSetting("ai_auto_terminal", "true")));
        switchUseTermuxBridge.setChecked("true".equals(repo.getSetting("use_termux_bridge", "false")));

        if (keystore.hasSecret(ModelConfig.KEY_API_KEY)) {
            etApiKey.setHint("API Key tersimpan terenkripsi (isi untuk mengganti)");
        }
        if (keystore.hasSecret(ModelConfig.KEY_SEARCH_API_KEY)) {
            etSearchKey.setHint("Search Key tersimpan terenkripsi (isi untuk mengganti)");
        }
    }

    private void saveAll() {
        repo.setSetting("ai_provider", PROVIDERS[spinnerProvider.getSelectedItemPosition()]);
        repo.setSetting("ai_base_url", etBaseUrl.getText().toString().trim());
        repo.setSetting("ai_models", etModels.getText().toString().trim());
        repo.setSetting("search_endpoint", etSearchUrl.getText().toString().trim());
        repo.setSetting("voice_lang", VOICE_LANGS[spinnerVoiceLang.getSelectedItemPosition()]);
        repo.setSetting("auto_tts", switchAutoTts.isChecked() ? "true" : "false");
        repo.setSetting("ai_streaming", switchStreaming.isChecked() ? "true" : "false");
        repo.setSetting("ai_auto_terminal", switchAutoTerminal.isChecked() ? "true" : "false");
        repo.setSetting("use_termux_bridge", switchUseTermuxBridge.isChecked() ? "true" : "false");

        String newKey = etApiKey.getText().toString().trim();
        if (!newKey.isEmpty()) {
            keystore.saveSecret(ModelConfig.KEY_API_KEY, newKey);
        }
        String newSearchKey = etSearchKey.getText().toString().trim();
        if (!newSearchKey.isEmpty()) {
            keystore.saveSecret(ModelConfig.KEY_SEARCH_API_KEY, newSearchKey);
        }

        Toast.makeText(this, "Pengaturan disimpan dengan aman", Toast.LENGTH_SHORT).show();
        finish();
    }
}
