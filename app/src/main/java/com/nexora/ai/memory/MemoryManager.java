package com.nexora.ai.memory;

import com.nexora.ai.db.NexoraRepository;
import com.nexora.ai.model.MemoryItem;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MemoryManager {
    private static final Pattern MEMORY_TAG_PATTERN =
            Pattern.compile("\\[MEMORY_PROPOSAL:\\s*(.+?)\\]", Pattern.CASE_INSENSITIVE);

    public static String buildMemoryInstruction() {
        return "Jika pengguna menyebutkan fakta jangka panjang yang penting (preferensi bahasa/stack, proyek aktif, atau aturan kerja), " +
               "tambahkan tepat satu tag di akhir respons: [MEMORY_PROPOSAL: ringkasan singkat fakta]. " +
               "Jangan mengusulkan memori untuk obrolan biasa.";
    }

    public static String buildMemoryContext(NexoraRepository repo, long projectId) {
        List<MemoryItem> items = repo.listMemories(projectId);
        if (items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("Memori pengguna yang tersimpan:\n");
        int count = Math.min(items.size(), 15);
        for (int i = 0; i < count; i++) {
            sb.append("- ").append(items.get(i).content).append("\n");
        }
        return sb.toString();
    }

    public static String extractProposal(String aiResponse) {
        if (aiResponse == null) return null;
        Matcher m = MEMORY_TAG_PATTERN.matcher(aiResponse);
        if (m.find()) {
            String proposed = m.group(1).trim();
            if (proposed.length() >= 6 && proposed.length() <= 240) {
                return proposed;
            }
        }
        return null;
    }

    public static String stripProposalTag(String aiResponse) {
        if (aiResponse == null) return "";
        return MEMORY_TAG_PATTERN.matcher(aiResponse).replaceAll("").trim();
    }
}
