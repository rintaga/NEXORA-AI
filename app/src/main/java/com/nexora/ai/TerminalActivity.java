package com.nexora.ai;

import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.terminal.TerminalExecutor;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TerminalActivity extends AppCompatActivity {
    private static final int MAX_LOG_CHARS = 16000;

    private SwitchMaterial switchBridge;
    private ScrollView scrollView;
    private TextView tvOutput;
    private EditText etCmd;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private NexoraRepository repo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_terminal);

        repo = new NexoraRepository(this);
        switchBridge = findViewById(R.id.switch_termux_bridge);
        scrollView = findViewById(R.id.scroll_terminal);
        tvOutput = findViewById(R.id.tv_terminal_output);
        etCmd = findViewById(R.id.et_terminal_cmd);

        switchBridge.setChecked("true".equals(repo.getSetting("use_termux_bridge", "false")));
        switchBridge.setOnCheckedChangeListener((b, checked) ->
                repo.setSetting("use_termux_bridge", checked ? "true" : "false"));

        appendOutput("NEXORA Terminal siap.\nWorkspace: " +
                TerminalExecutor.getWorkspaceDir(this).getAbsolutePath() +
                "\nMode default: Android Shell (/system/bin/sh).\nAktifkan switch di atas jika menjalankan backend/termux_bridge.js di Termux.\n\n");

        findViewById(R.id.btn_run_cmd).setOnClickListener(v -> runCommand());
        findViewById(R.id.btn_clear_terminal).setOnClickListener(v -> tvOutput.setText(""));
    }

    private void runCommand() {
        String cmd = etCmd.getText().toString().trim();
        if (cmd.isEmpty()) return;
        etCmd.setText("");

        appendOutput("$ " + cmd + "\n");
        boolean useBridge = switchBridge.isChecked();

        executor.execute(() -> {
            String result = TerminalExecutor.execute(this, cmd, useBridge);
            runOnUiThread(() -> appendOutput(result + "\n"));
        });
    }

    private void appendOutput(String text) {
        String current = tvOutput.getText().toString() + text;
        if (current.length() > MAX_LOG_CHARS) {
            current = current.substring(current.length() - MAX_LOG_CHARS);
        }
        tvOutput.setText(current);
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
