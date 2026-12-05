package com.nexora.ai;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.model.Project;
import com.nexora.ai.ui.ProjectAdapter;

import java.util.ArrayList;
import java.util.List;

public class ProjectsActivity extends AppCompatActivity {
    private NexoraRepository repo;
    private final List<Project> projects = new ArrayList<>();
    private ProjectAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_projects);
        repo = new NexoraRepository(this);

        RecyclerView rv = findViewById(R.id.recycler_projects);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ProjectAdapter(projects, new ProjectAdapter.Listener() {
            @Override
            public void onOpen(Project p) {
                Intent i = new Intent(ProjectsActivity.this, MainActivity.class);
                i.putExtra("project_id", p.id);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(i);
                finish();
            }

            @Override
            public void onDelete(Project p) {
                repo.deleteProject(p.id);
                refresh();
            }
        });
        rv.setAdapter(adapter);

        findViewById(R.id.btn_add_project).setOnClickListener(v -> showCreateDialog());
        refresh();
    }

    private void refresh() {
        projects.clear();
        projects.addAll(repo.listProjects());
        adapter.notifyDataSetChanged();
    }

    private void showCreateDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 10);

        EditText etName = new EditText(this);
        etName.setHint("Nama Project");
        EditText etDesc = new EditText(this);
        etDesc.setHint("Deskripsi singkat");
        EditText etPrompt = new EditText(this);
        etPrompt.setHint("Konteks / Instruksi AI khusus project");

        layout.addView(etName);
        layout.addView(etDesc);
        layout.addView(etPrompt);

        new AlertDialog.Builder(this)
                .setTitle("Buat Project Baru")
                .setView(layout)
                .setPositiveButton("Simpan", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (!name.isEmpty()) {
                        repo.createProject(name, etDesc.getText().toString().trim(), etPrompt.getText().toString().trim());
                        refresh();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
