package com.nexora.ai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.navigation.NavigationView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.nexora.ai.ai.AiClient;
import com.nexora.ai.ai.ModelConfig;
import com.nexora.ai.ai.StreamCallback;
import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.files.FileProcessor;
import com.nexora.ai.github.GitHubRepoClient;
import com.nexora.ai.memory.MemoryManager;
import com.nexora.ai.model.ChatMessage;
import com.nexora.ai.model.Conversation;
import com.nexora.ai.model.FileAttachment;
import com.nexora.ai.model.Project;
import com.nexora.ai.model.SearchResult;
import com.nexora.ai.search.WebSearchClient;
import com.nexora.ai.security.KeystoreManager;
import com.nexora.ai.ui.ChatAdapter;
import com.nexora.ai.ui.ConversationAdapter;
import com.nexora.ai.ui.GitHubRepoDialog;
import com.nexora.ai.terminal.TerminalExecutor;
import com.nexora.ai.ui.MarkdownWebViewDialog;
import com.nexora.ai.voice.VoiceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final int PAGE_SIZE = 20;
    private static final int REQ_AUDIO = 1001;

    private DrawerLayout drawerLayout;
    private RecyclerView recyclerChat, recyclerConversations;
    private EditText etMessage;
    private Spinner spinnerModel;
    private SwitchMaterial switchWebSearch;
    private TextView tvChatTitle, tvActiveProject, tvMemoryProposal, tvAttachmentName;
    private LinearLayout bannerMemory, layoutAttachmentPreview;
    private Button btnLoadOlder;

    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(2);
    private NexoraRepository repo;
    private KeystoreManager keystore;
    private AiClient aiClient;
    private WebSearchClient searchClient;
    private GitHubRepoClient githubClient;
    private VoiceManager voiceManager;
    private ModelConfig modelConfig;

    private final List<ChatMessage> messages = new ArrayList<>();
    private final List<Conversation> conversations = new ArrayList<>();
    private ChatAdapter chatAdapter;
    private ConversationAdapter convAdapter;

    private long currentProjectId = 0;
    private long currentConversationId = -1;
    private int loadedMessageOffset = 0;
    private FileAttachment pendingAttachment = null;
    private String pendingMemoryProposal = null;
    private boolean isSending = false;
    private int autoTerminalSteps = 0;
    private static final Pattern EXEC_CMD_PATTERN = Pattern.compile("\\[EXEC_CMD:\\s*(.+?)\\]");

    private final ActivityResultLauncher<String[]> filePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFileSelected);

    private final ActivityResultLauncher<String[]> imagePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFileSelected);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repo = new NexoraRepository(this);
        keystore = new KeystoreManager(this);
        ModelConfig.bootstrapDefaults(repo, keystore);
        aiClient = new AiClient(ioExecutor);
        searchClient = new WebSearchClient(ioExecutor);
        githubClient = new GitHubRepoClient(ioExecutor);
        voiceManager = new VoiceManager(this);

        initViews();
        handleIntentExtras(getIntent());
        reloadModelSelector();
        loadConversationsList();
        startOrLoadLatestConversation();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntentExtras(intent);
        loadConversationsList();
        startOrLoadLatestConversation();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadModelSelector();
        voiceManager.setLanguageTag(repo.getSetting("voice_lang", "id-ID"));
    }

    private void handleIntentExtras(Intent intent) {
        if (intent != null && intent.hasExtra("project_id")) {
            currentProjectId = intent.getLongExtra("project_id", 0);
            currentConversationId = -1;
        }
        Project p = repo.getProject(currentProjectId);
        tvActiveProject.setText(p != null ? "Project: " + p.name : "Project: Umum");
    }

    private void initViews() {
        drawerLayout = findViewById(R.id.drawer_layout);
        recyclerChat = findViewById(R.id.recycler_chat);
        recyclerConversations = findViewById(R.id.recycler_conversations);
        etMessage = findViewById(R.id.et_message);
        spinnerModel = findViewById(R.id.spinner_model);
        switchWebSearch = findViewById(R.id.switch_web_search);
        tvChatTitle = findViewById(R.id.tv_chat_title);
        tvActiveProject = findViewById(R.id.tv_active_project);
        tvMemoryProposal = findViewById(R.id.tv_memory_proposal);
        tvAttachmentName = findViewById(R.id.tv_attachment_name);
        bannerMemory = findViewById(R.id.banner_memory_proposal);
        layoutAttachmentPreview = findViewById(R.id.layout_attachment_preview);
        btnLoadOlder = findViewById(R.id.btn_load_older);

        ImageButton btnMenu = findViewById(R.id.btn_menu);
        ImageButton btnSend = findViewById(R.id.btn_send);
        ImageButton btnAttach = findViewById(R.id.btn_attach_file);
        ImageButton btnImage = findViewById(R.id.btn_attach_image);
        ImageButton btnMic = findViewById(R.id.btn_mic);
        ImageButton btnCodeMode = findViewById(R.id.btn_code_mode);

        btnMenu.setOnClickListener(v -> drawerLayout.openDrawer(GravityCompat.START));
        btnCodeMode.setOnClickListener(v -> startActivity(new Intent(this, CodeAssistantActivity.class)));

        chatAdapter = new ChatAdapter(messages, new ChatAdapter.MessageActionListener() {
            @Override
            public void onRenderRich(ChatMessage msg) {
                MarkdownWebViewDialog.show(MainActivity.this, msg.content);
            }

            @Override
            public void onSpeak(ChatMessage msg) {
                voiceManager.speak(msg.content);
            }
        });
        LinearLayoutManager chatLm = new LinearLayoutManager(this);
        chatLm.setStackFromEnd(true);
        recyclerChat.setLayoutManager(chatLm);
        recyclerChat.setAdapter(chatAdapter);

        convAdapter = new ConversationAdapter(conversations, conv -> {
            currentConversationId = conv.id;
            currentProjectId = conv.projectId;
            loadMessagesInitial();
            drawerLayout.closeDrawer(GravityCompat.START);
        });
        recyclerConversations.setLayoutManager(new LinearLayoutManager(this));
        recyclerConversations.setAdapter(convAdapter);

        NavigationView nav = findViewById(R.id.navigation_view);
        nav.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            drawerLayout.closeDrawer(GravityCompat.START);
            if (id == R.id.nav_new_chat) {
                createNewConversation();
            } else if (id == R.id.nav_projects) {
                startActivity(new Intent(this, ProjectsActivity.class));
            } else if (id == R.id.nav_memory) {
                startActivity(new Intent(this, MemoryActivity.class));
            } else if (id == R.id.nav_code_assistant) {
                startActivity(new Intent(this, CodeAssistantActivity.class));
            } else if (id == R.id.nav_github_repo) {
                openGitHubImport();
            } else if (id == R.id.nav_terminal) {
                startActivity(new Intent(this, TerminalActivity.class));
            } else if (id == R.id.nav_settings) {
                startActivity(new Intent(this, SettingsActivity.class));
            }
            return true;
        });

        btnLoadOlder.setOnClickListener(v -> loadOlderMessages());
        btnSend.setOnClickListener(v -> onSendClicked());

        btnAttach.setOnClickListener(v -> filePickerLauncher.launch(new String[]{
                "text/*", "application/pdf", "application/json", "application/xml",
                "application/zip", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/octet-stream"
        }));

        btnImage.setOnClickListener(v -> imagePickerLauncher.launch(new String[]{
                "image/png", "image/jpeg"
        }));

        findViewById(R.id.btn_clear_attachment).setOnClickListener(v -> clearAttachment());

        btnMic.setOnClickListener(v -> startVoiceInput());

        findViewById(R.id.btn_memory_approve).setOnClickListener(v -> {
            if (pendingMemoryProposal != null) {
                repo.saveMemory(currentProjectId, "auto", pendingMemoryProposal);
                Toast.makeText(this, "Memori disimpan", Toast.LENGTH_SHORT).show();
            }
            bannerMemory.setVisibility(View.GONE);
            pendingMemoryProposal = null;
        });

        findViewById(R.id.btn_memory_reject).setOnClickListener(v -> {
            bannerMemory.setVisibility(View.GONE);
            pendingMemoryProposal = null;
        });
    }

    private void reloadModelSelector() {
        modelConfig = ModelConfig.load(repo);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, modelConfig.modelList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerModel.setAdapter(adapter);
        int idx = modelConfig.modelList.indexOf(modelConfig.activeModel);
        if (idx >= 0) spinnerModel.setSelection(idx);

        spinnerModel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String selected = modelConfig.modelList.get(position);
                modelConfig.activeModel = selected;
                repo.setSetting("ai_active_model", selected);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void loadConversationsList() {
        conversations.clear();
        conversations.addAll(repo.listConversations(currentProjectId > 0 ? currentProjectId : -1, 30, 0));
        convAdapter.notifyDataSetChanged();
    }

    private void startOrLoadLatestConversation() {
        if (currentConversationId > 0) {
            loadMessagesInitial();
            return;
        }
        if (!conversations.isEmpty()) {
            currentConversationId = conversations.get(0).id;
            tvChatTitle.setText(conversations.get(0).title);
            loadMessagesInitial();
        } else {
            createNewConversation();
        }
    }

    private void createNewConversation() {
        currentConversationId = repo.createConversation(currentProjectId, "Percakapan Baru", modelConfig.activeModel);
        tvChatTitle.setText("Percakapan Baru");
        messages.clear();
        loadedMessageOffset = 0;
        btnLoadOlder.setVisibility(View.GONE);
        chatAdapter.notifyDataSetChanged();
        loadConversationsList();
    }

    private void loadMessagesInitial() {
        messages.clear();
        List<ChatMessage> page = repo.getMessagesPage(currentConversationId, PAGE_SIZE, 0);
        messages.addAll(page);
        loadedMessageOffset = page.size();
        int total = repo.countMessages(currentConversationId);
        btnLoadOlder.setVisibility(loadedMessageOffset < total ? View.VISIBLE : View.GONE);
        chatAdapter.notifyDataSetChanged();
        if (!messages.isEmpty()) recyclerChat.scrollToPosition(messages.size() - 1);
    }

    private void loadOlderMessages() {
        List<ChatMessage> older = repo.getMessagesPage(currentConversationId, PAGE_SIZE, loadedMessageOffset);
        if (!older.isEmpty()) {
            messages.addAll(0, older);
            loadedMessageOffset += older.size();
            chatAdapter.notifyItemRangeInserted(0, older.size());
        }
        int total = repo.countMessages(currentConversationId);
        btnLoadOlder.setVisibility(loadedMessageOffset < total ? View.VISIBLE : View.GONE);
    }

    private void onFileSelected(Uri uri) {
        if (uri == null) return;
        ioExecutor.execute(() -> {
            try {
                FileAttachment att = FileProcessor.processUri(this, uri);
                att.projectId = currentProjectId;
                att.conversationId = currentConversationId;
                repo.saveFileMetadata(att);
                runOnUiThread(() -> {
                    pendingAttachment = att;
                    tvAttachmentName.setText(att.displayName);
                    layoutAttachmentPreview.setVisibility(View.VISIBLE);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Gagal membaca file: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }


    private void openGitHubImport() {
        GitHubRepoDialog.show(this, githubClient, (displayName, content) -> {
            FileAttachment att = new FileAttachment();
            att.projectId = currentProjectId;
            att.conversationId = currentConversationId;
            att.displayName = displayName;
            att.mimeType = "text/plain";
            att.uriString = "github://imported";
            att.extractedText = content;
            att.sizeBytes = content.length();
            pendingAttachment = att;
            tvAttachmentName.setText(displayName);
            layoutAttachmentPreview.setVisibility(View.VISIBLE);
        });
    }

    private void clearAttachment() {
        pendingAttachment = null;
        layoutAttachmentPreview.setVisibility(View.GONE);
    }

    private void onSendClicked() {
        if (isSending) return;
        String text = etMessage.getText().toString().trim();
        if (text.isEmpty() && pendingAttachment == null) return;

        if (!keystore.hasSecret(ModelConfig.KEY_API_KEY)) {
            Toast.makeText(this, R.string.api_key_missing, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }

        if (pendingAttachment != null) {
            new AlertDialog.Builder(this)
                    .setTitle("Konfirmasi Kirim File")
                    .setMessage("Kirim "" + pendingAttachment.displayName + "" ke API AI (" + modelConfig.provider + ")?")
                    .setPositiveButton("Kirim", (d, w) -> proceedSend(text))
                    .setNegativeButton("Batal", null)
                    .show();
        } else {
            proceedSend(text);
        }
    }

    private void proceedSend(String rawText) {
        isSending = true;
        autoTerminalSteps = 0;
        etMessage.setText("");

        final FileAttachment attToSend = pendingAttachment;
        clearAttachment();

        String displayContent = rawText.isEmpty() && attToSend != null
                ? "Analisis lampiran: " + attToSend.displayName
                : rawText;

        ChatMessage userMsg = new ChatMessage(currentConversationId, "user", displayContent);
        if (attToSend != null) {
            userMsg.hasAttachment = true;
            userMsg.attachmentName = attToSend.displayName;
        }
        userMsg.id = repo.insertMessage(userMsg);
        messages.add(userMsg);
        chatAdapter.notifyItemInserted(messages.size() - 1);
        recyclerChat.scrollToPosition(messages.size() - 1);

        if (messages.size() == 1) {
            String title = displayContent.length() > 32 ? displayContent.substring(0, 32) + "..." : displayContent;
            repo.updateConversationTitle(currentConversationId, title);
            tvChatTitle.setText(title);
            loadConversationsList();
        }

        if (switchWebSearch.isChecked()) {
            String searchUrl = repo.getSetting("search_endpoint", "");
            String searchKey = keystore.getSecret(ModelConfig.KEY_SEARCH_API_KEY);
            searchClient.search(displayContent, searchUrl, searchKey, new WebSearchClient.SearchCallback() {
                @Override
                public void onSuccess(List<SearchResult> results) {
                    StringBuilder sb = new StringBuilder();
                    if (!results.isEmpty()) {
                        sb.append("Hasil pencarian web aktual:\n");
                        for (SearchResult r : results) {
                            sb.append("- ").append(r.title).append(" (").append(r.url).append("): ")
                              .append(r.snippet).append("\n");
                        }
                    } else {
                        sb.append("Pencarian web dijalankan tetapi tidak ada hasil yang ditemukan.\n");
                    }
                    dispatchAiRequest(attToSend, sb.toString());
                }

                @Override
                public void onFailure(String reason) {
                    Toast.makeText(MainActivity.this, "Web Search gagal: " + reason, Toast.LENGTH_SHORT).show();
                    dispatchAiRequest(attToSend, "Catatan: Pencarian web gagal dijalankan (" + reason + ").");
                }
            });
        } else {
            dispatchAiRequest(attToSend, "");
        }
    }

    private void dispatchAiRequest(FileAttachment att, String searchContext) {
        ChatMessage aiMsg = new ChatMessage(currentConversationId, "assistant", "...");
        aiMsg.id = repo.insertMessage(aiMsg);
        messages.add(aiMsg);
        int aiIndex = messages.size() - 1;
        chatAdapter.notifyItemInserted(aiIndex);

        StringBuilder sysPrompt = new StringBuilder();
        sysPrompt.append("Anda adalah NEXORA AI, asisten AI pribadi yang akurat, ringkas, dan membantu.\n");
        Project p = repo.getProject(currentProjectId);
        if (p != null && p.systemPrompt != null && !p.systemPrompt.isEmpty()) {
            sysPrompt.append("Konteks Project (").append(p.name).append("): ").append(p.systemPrompt).append("\n");
        }
        String memCtx = MemoryManager.buildMemoryContext(repo, currentProjectId);
        if (!memCtx.isEmpty()) sysPrompt.append(memCtx).append("\n");
        if (searchContext != null && !searchContext.isEmpty()) sysPrompt.append(searchContext).append("\n");
        sysPrompt.append(MemoryManager.buildMemoryInstruction());
        if ("true".equals(repo.getSetting("ai_auto_terminal", "true"))) {
            sysPrompt.append("\nJika Anda perlu menjalankan perintah terminal Linux/Android untuk mengecek file, kompilasi, atau debugging, tulis tepat satu tag di akhir respons: [EXEC_CMD: perintah_shell]. Output terminal akan dikirimkan kembali ke Anda.");
        }

        // Build bounded context window (max 12 recent messages for 2GB RAM safety)
        int start = Math.max(0, messages.size() - 13);
        List<ChatMessage> contextWindow = new ArrayList<>();
        for (int i = start; i < aiIndex; i++) {
            ChatMessage orig = messages.get(i);
            ChatMessage copy = new ChatMessage(orig.conversationId, orig.role, orig.content);
            if (i == aiIndex - 1 && att != null && !att.isImage && att.extractedText != null) {
                copy.content = orig.content + "\n\n[Isi File " + att.displayName + "]:\n" + att.extractedText;
            }
            contextWindow.add(copy);
        }

        String apiKey = keystore.getSecret(ModelConfig.KEY_API_KEY);
        final StringBuilder streamBuffer = new StringBuilder();

        aiClient.sendChat(modelConfig, apiKey, sysPrompt.toString(), contextWindow, att, new StreamCallback() {
            @Override
            public void onToken(String deltaText) {
                streamBuffer.append(deltaText);
                aiMsg.content = streamBuffer.toString();
                chatAdapter.notifyItemChanged(aiIndex);
            }

            @Override
            public void onComplete(String fullText) {
                isSending = false;
                String proposal = MemoryManager.extractProposal(fullText);
                String cleaned = MemoryManager.stripProposalTag(fullText);
                aiMsg.content = cleaned;
                repo.updateMessageContent(aiMsg.id, cleaned);
                chatAdapter.notifyItemChanged(aiIndex);
                recyclerChat.scrollToPosition(aiIndex);

                if (proposal != null) {
                    pendingMemoryProposal = proposal;
                    tvMemoryProposal.setText("Simpan ke Memori?\n"" + proposal + """);
                    bannerMemory.setVisibility(View.VISIBLE);
                }

                if ("true".equals(repo.getSetting("auto_tts", "false"))) {
                    voiceManager.speak(cleaned);
                }
            }

            @Override
            public void onError(String errorMessage) {
                isSending = false;
                aiMsg.content = "Error: " + errorMessage;
                repo.updateMessageContent(aiMsg.id, aiMsg.content);
                chatAdapter.notifyItemChanged(aiIndex);
            }
        });
    }

    private void startVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        voiceManager.startListening(new VoiceManager.SttListener() {
            @Override
            public void onSpeechResult(String text) {
                etMessage.setText(text);
            }
            @Override
            public void onSpeechError(String error) {
                Toast.makeText(MainActivity.this, error, Toast.LENGTH_SHORT).show();
            }
            @Override
            public void onListeningState(boolean listening) {
                Toast.makeText(MainActivity.this, listening ? "Mendengarkan..." : "Selesai", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startVoiceInput();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        voiceManager.shutdown();
        ioExecutor.shutdownNow();
    }
}
