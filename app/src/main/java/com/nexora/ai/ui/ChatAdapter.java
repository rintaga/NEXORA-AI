package com.nexora.ai.ui;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.ai.R;
import com.nexora.ai.model.ChatMessage;

import java.util.List;

public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {
    public interface MessageActionListener {
        void onRenderRich(ChatMessage msg);
        void onSpeak(ChatMessage msg);
    }

    private final List<ChatMessage> items;
    private final MessageActionListener listener;

    public ChatAdapter(List<ChatMessage> items, MessageActionListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat_message, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        ChatMessage m = items.get(pos);
        boolean isUser = "user".equals(m.role);

        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) h.bubble.getLayoutParams();
        lp.gravity = isUser ? Gravity.END : Gravity.START;
        h.bubble.setLayoutParams(lp);
        h.bubble.setBackgroundColor(ContextCompat.getColor(h.itemView.getContext(),
                isUser ? R.color.nexora_user_bubble : R.color.nexora_ai_bubble));

        h.tvRole.setText(isUser ? "Anda" : "NEXORA AI");
        h.tvContent.setText(m.content);

        if (m.hasAttachment && m.attachmentName != null) {
            h.tvAttachment.setVisibility(View.VISIBLE);
            h.tvAttachment.setText("Lampiran: " + m.attachmentName);
        } else {
            h.tvAttachment.setVisibility(View.GONE);
        }

        h.actions.setVisibility(isUser ? View.GONE : View.VISIBLE);
        h.btnRender.setOnClickListener(v -> listener.onRenderRich(m));
        h.btnSpeak.setOnClickListener(v -> listener.onSpeak(m));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        LinearLayout bubble, actions;
        TextView tvRole, tvAttachment, tvContent, btnRender, btnSpeak;

        VH(View v) {
            super(v);
            bubble = v.findViewById(R.id.bubble_container);
            actions = v.findViewById(R.id.layout_message_actions);
            tvRole = v.findViewById(R.id.tv_role);
            tvAttachment = v.findViewById(R.id.tv_attachment_badge);
            tvContent = v.findViewById(R.id.tv_content);
            btnRender = v.findViewById(R.id.btn_render_rich);
            btnSpeak = v.findViewById(R.id.btn_speak_msg);
        }
    }
}
