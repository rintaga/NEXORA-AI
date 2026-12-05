package com.nexora.ai.ai;

import com.nexora.ai.BuildConfig;
import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.security.KeystoreManager;

import java.util.ArrayList;
import java.util.List;

public class ModelConfig {
    public static final String PROVIDER_OPENAI = "OpenAI-Compatible";
    public static final String PROVIDER_GEMINI = "Google Gemini";
    public static final String PROVIDER_ANTHROPIC = "Anthropic-Compatible";

    public static final String KEY_API_KEY = "ai_api_key";
    public static final String KEY_SEARCH_API_KEY = "search_api_key";

    public String provider;
    public String baseUrl;
    public String activeModel;
    public List<String> modelList;
    public boolean streamingEnabled;

    public static void bootstrapDefaults(NexoraRepository repo, KeystoreManager keystore) {
        if (!keystore.hasSecret(KEY_API_KEY) && BuildConfig.DEFAULT_API_KEY != null && !BuildConfig.DEFAULT_API_KEY.isEmpty()) {
            keystore.saveSecret(KEY_API_KEY, BuildConfig.DEFAULT_API_KEY);
        }
        if (!keystore.hasSecret(KEY_SEARCH_API_KEY) && BuildConfig.DEFAULT_SEARCH_KEY != null && !BuildConfig.DEFAULT_SEARCH_KEY.isEmpty()) {
            keystore.saveSecret(KEY_SEARCH_API_KEY, BuildConfig.DEFAULT_SEARCH_KEY);
        }
        if (repo.getSetting("ai_provider", "").isEmpty() && !BuildConfig.DEFAULT_PROVIDER.isEmpty()) {
            repo.setSetting("ai_provider", BuildConfig.DEFAULT_PROVIDER);
        }
        if (repo.getSetting("ai_base_url", "").isEmpty() && !BuildConfig.DEFAULT_BASE_URL.isEmpty()) {
            repo.setSetting("ai_base_url", BuildConfig.DEFAULT_BASE_URL);
        }
        if (repo.getSetting("ai_models", "").isEmpty() && !BuildConfig.DEFAULT_MODELS.isEmpty()) {
            repo.setSetting("ai_models", BuildConfig.DEFAULT_MODELS);
        }
        if (repo.getSetting("search_endpoint", "").isEmpty() && !BuildConfig.DEFAULT_SEARCH_ENDPOINT.isEmpty()) {
            repo.setSetting("search_endpoint", BuildConfig.DEFAULT_SEARCH_ENDPOINT);
        }
    }

    public static ModelConfig load(NexoraRepository repo) {
        ModelConfig cfg = new ModelConfig();
        cfg.provider = repo.getSetting("ai_provider", PROVIDER_OPENAI);
        cfg.baseUrl = repo.getSetting("ai_base_url", "https://api.openai.com/v1");
        String rawModels = repo.getSetting("ai_models", "gpt-4o-mini, gpt-4o, gemini-2.0-flash");
        cfg.modelList = new ArrayList<>();
        for (String m : rawModels.split(",")) {
            String trimmed = m.trim();
            if (!trimmed.isEmpty()) cfg.modelList.add(trimmed);
        }
        if (cfg.modelList.isEmpty()) cfg.modelList.add("gpt-4o-mini");
        cfg.activeModel = repo.getSetting("ai_active_model", cfg.modelList.get(0));
        cfg.streamingEnabled = "true".equals(repo.getSetting("ai_streaming", "true"));
        return cfg;
    }
}
