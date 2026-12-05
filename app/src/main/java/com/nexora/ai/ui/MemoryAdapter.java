package com.nexora.ai.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.R;
import com.nexora.ai.model.MemoryItem;

import java.util.List;

public class MemoryAdapter extends RecyclerView.Adapter<MemoryAdapter.VH> {
    public interface Listener {
        void onEdit(MemoryItem m);
        void onDelete(MemoryItem m);
    }

    private final List<MemoryItem> items;
    private final Listener listener;

    public MemoryAdapter(List<MemoryItem> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_memory, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        MemoryItem m = items.get(pos);
        h.cat.setText(m.projectId > 0 ? "PROJECT #" + m.projectId : "GLOBAL");
        h.content.setText(m.content);
        h.btnEdit.setOnClickListener(v -> listener.onEdit(m));
        h.btnDelete.setOnClickListener(v -> listener.onDelete(m));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView cat, content;
        Button btnEdit, btnDelete;
        VH(View v) {
            super(v);
            cat = v.findViewById(R.id.tv_memory_category);
            content = v.findViewById(R.id.tv_memory_content);
            btnEdit = v.findViewById(R.id.btn_memory_edit);
            btnDelete = v.findViewById(R.id.btn_memory_delete);
        }
    }
}
