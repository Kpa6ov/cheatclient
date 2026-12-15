package com.he.cheatclient.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Mouse-independent tooltip layout. The participant rail always remains unobstructed. */
final class ClientChatPeerCard {
    record Box(int x, int y, int w, int h) {}

    private ClientChatPeerCard() {}

    static int width(int panelLeft, int panelRight, int gap, int wanted, int min, int screenWidth) {
        int left = Math.max(0, panelLeft - gap);
        int right = Math.max(0, screenWidth - panelRight - gap);
        return Math.min(wanted, left >= min ? left : right);
    }

    static Box place(int panelLeft, int panelRight, int rowCenter, int gap, int wanted, int height,
                     int min, int screenWidth, int screenHeight) {
        int w = width(panelLeft, panelRight, gap, wanted, min, screenWidth);
        if (w < min || height <= 0 || screenHeight <= 0) return null;
        int h = Math.min(height, screenHeight);
        int x = panelLeft - gap >= min ? panelLeft - gap - w : panelRight + gap;
        return new Box(x, Math.clamp(rowCenter - h / 2, 0, screenHeight - h), w, h);
    }

    static List<String> wrap(String value, int width, ToIntFunction<String> measure) {
        if (value.isEmpty() || width <= 0) return List.of();
        ArrayList<String> lines = new ArrayList<>();
        int start = 0, end = 0;
        while (end < value.length()) {
            int next = value.offsetByCodePoints(end, 1);
            if (end > start && measure.applyAsInt(value.substring(start, next)) > width) {
                lines.add(value.substring(start, end));
                start = end;
            }
            end = next;
        }
        lines.add(value.substring(start));
        return List.copyOf(lines);
    }
}
