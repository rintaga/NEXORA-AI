package com.nexora.ai.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.R;
import com.nexora.ai.model.Project;

import java.util.List;

public class ProjectAdapter extends RecyclerView.Adapter<ProjectAdapter.VH> {
    public interface Listener {
        void onOpen(Project p);
        void onDelete(Project p);
    }

    private final List<Project> items;
    private final Listener listener;

    public ProjectAdapter(List<Project> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_project, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Project p = items.get(pos);
        h.name.setText(p.name);
        h.desc.setText(p.description == null || p.description.isEmpty() ? "Tanpa deskripsi" : p.description);
        h.btnOpen.setOnClickListener(v -> listener.onOpen(p));
        h.btnDelete.setOnClickListener(v -> listener.onDelete(p));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView name, desc;
        Button btnOpen, btnDelete;
        VH(View v) {
            super(v);
            name = v.findViewById(R.id.tv_project_name);
            desc = v.findViewById(R.id.tv_project_desc);
            btnOpen = v.findViewById(R.id.btn_project_open);
            btnDelete = v.findViewById(R.id.btn_project_delete);
        }
    }
}
