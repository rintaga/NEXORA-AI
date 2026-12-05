package com.nexora.ai;

import android.os.Bundle;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.model.MemoryItem;
import com.nexora.ai.ui.MemoryAdapter;

import java.util.ArrayList;
import java.util.List;

public class MemoryActivity extends AppCompatActivity {
    private NexoraRepository repo;
    private final List<MemoryItem> memories = new ArrayList<>();
    private MemoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_memory);
        repo = new NexoraRepository(this);

        RecyclerView rv = findViewById(R.id.recycler_memory);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MemoryAdapter(memories, new MemoryAdapter.Listener() {
            @Override
            public void onEdit(MemoryItem m) {
                EditText et = new EditText(MemoryActivity.this);
                et.setText(m.content);
                new AlertDialog.Builder(MemoryActivity.this)
                        .setTitle("Edit Memori")
                        .setView(et)
                        .setPositiveButton("Simpan", (d, w) -> {
                            repo.updateMemory(m.id, et.getText().toString().trim());
                            refresh();
                        })
                        .setNegativeButton("Batal", null)
                        .show();
            }

            @Override
            public void onDelete(MemoryItem m) {
                repo.deleteMemory(m.id);
                refresh();
            }
        });
        rv.setAdapter(adapter);

        findViewById(R.id.btn_add_memory).setOnClickListener(v -> {
            EditText et = new EditText(this);
            et.setHint("Tulis fakta atau preferensi...");
            new AlertDialog.Builder(this)
                    .setTitle("Tambah Memori")
                    .setView(et)
                    .setPositiveButton("Simpan", (d, w) -> {
                        String val = et.getText().toString().trim();
                        if (!val.isEmpty()) {
                            repo.saveMemory(0, "manual", val);
                            refresh();
                        }
                    })
                    .setNegativeButton("Batal", null)
                    .show();
        });

        refresh();
    }

    private void refresh() {
        memories.clear();
        memories.addAll(repo.listMemories(0));
        adapter.notifyDataSetChanged();
    }
}
