package com.nexora.ai.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.R;
import com.nexora.ai.model.Conversation;

import java.util.List;

public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.VH> {
    public interface OnConvClickListener {
        void onClick(Conversation conv);
    }

    private final List<Conversation> items;
    private final OnConvClickListener listener;

    public ConversationAdapter(List<Conversation> items, OnConvClickListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_conversation, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Conversation c = items.get(pos);
        h.title.setText(c.title);
        h.meta.setText(c.model != null ? c.model : "Default");
        h.itemView.setOnClickListener(v -> listener.onClick(c));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, meta;
        VH(View v) {
            super(v);
            title = v.findViewById(R.id.tv_conv_title);
            meta = v.findViewById(R.id.tv_conv_meta);
        }
    }
}
