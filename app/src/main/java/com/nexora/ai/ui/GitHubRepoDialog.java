package com.nexora.ai.ui;

import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.nexora.ai.github.GitHubRepoClient;

import java.util.ArrayList;
import java.util.List;

public class GitHubRepoDialog {
    public interface OnRepoImported {
        void onImported(String displayName, String content);
    }

    public static void show(Context context, GitHubRepoClient client, OnRepoImported listener) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 10);

        EditText etUrl = new EditText(context);
        etUrl.setHint("https://github.com/owner/repo");
        EditText etFilter = new EditText(context);
        etFilter.setHint("Filter ekstensi/nama (opsional, misal: .h atau mod/)");

        layout.addView(etUrl);
        layout.addView(etFilter);

        new AlertDialog.Builder(context)
                .setTitle("Ambil Repo GitHub")
                .setMessage("Masukkan URL repository GitHub publik apa saja untuk membaca struktur & file header/kodenya.")
                .setView(layout)
                .setPositiveButton("Pindai Repo", (d, w) -> {
                    String url = etUrl.getText().toString().trim();
                    String filter = etFilter.getText().toString().trim().toLowerCase();
                    if (url.isEmpty()) return;

                    Toast.makeText(context, "Memindai repository GitHub...", Toast.LENGTH_SHORT).show();
                    client.fetchRepoTree(url, new GitHubRepoClient.TreeCallback() {
                        @Override
                        public void onSuccess(GitHubRepoClient.RepoInfo info) {
                            List<String> filtered = new ArrayList<>();
                            for (String path : info.codeFiles) {
                                if (filter.isEmpty() || path.toLowerCase().contains(filter)) {
                                    filtered.add(path);
                                }
                            }
                            if (filtered.isEmpty()) {
                                Toast.makeText(context, "Tidak ada file kode/header yang cocok.", Toast.LENGTH_LONG).show();
                                return;
                            }
                            showFilePickerDialog(context, client, info, filtered, listener);
                        }

                        @Override
                        public void onError(String message) {
                            Toast.makeText(context, "Error: " + message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private static void showFilePickerDialog(
            Context context,
            GitHubRepoClient client,
            GitHubRepoClient.RepoInfo info,
            List<String> files,
            OnRepoImported listener) {

        int limit = Math.min(files.size(), 80);
        String[] names = new String[limit];
        boolean[] checked = new boolean[limit];
        for (int i = 0; i < limit; i++) {
            names[i] = files.get(i);
        }

        new AlertDialog.Builder(context)
                .setTitle(info.owner + "/" + info.repo + " (" + files.size() + " file)")
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Impor File Terpilih", (d, w) -> {
                    List<String> selected = new ArrayList<>();
                    for (int i = 0; i < limit; i++) {
                        if (checked[i]) selected.add(names[i]);
                    }
                    if (selected.isEmpty()) {
                        // Jika tidak ada yang dicentang, kirim daftar struktur file saja
                        StringBuilder tree = new StringBuilder("Struktur Repo " + info.owner + "/" + info.repo + ":\n");
                        for (int i = 0; i < Math.min(files.size(), 150); i++) {
                            tree.append("- ").append(files.get(i)).append("\n");
                        }
                        listener.onImported("GitHub: " + info.repo + " (struktur)", tree.toString());
                        return;
                    }
                    Toast.makeText(context, "Mengunduh " + selected.size() + " file...", Toast.LENGTH_SHORT).show();
                    client.fetchSelectedFiles(info, selected, new GitHubRepoClient.FilesCallback() {
                        @Override
                        public void onSuccess(String combinedContent) {
                            listener.onImported("GitHub: " + info.repo + " (" + selected.size() + " file)", combinedContent);
                        }

                        @Override
                        public void onError(String message) {
                            Toast.makeText(context, "Gagal unduh: " + message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNeutralButton("Kirim Struktur Saja", (d, w) -> {
                    StringBuilder tree = new StringBuilder("Struktur Repo " + info.owner + "/" + info.repo + ":\n");
                    for (int i = 0; i < Math.min(files.size(), 150); i++) {
                        tree.append("- ").append(files.get(i)).append("\n");
                    }
                    listener.onImported("GitHub: " + info.repo + " (struktur)", tree.toString());
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
