// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import java.util.*;
import net.minecraft.client.MinecraftClient;

final class HudArrange {
    private HudArrange() {}

    static List<HudBox> movable() {
        return HudEditor.boxes().stream().filter(b -> HudEditor.selected.contains(b.owner())
                && !b.style().locked.get()).toList();
    }

    static void nudge(int dx, int dy) {
        translate(movable(), dx, dy);
    }

    /** Clamp a group as one rectangle instead of squeezing its members at the edges. */
    static void translate(List<HudBox> boxes, int dx, int dy) {
        var window = MinecraftClient.getInstance().getWindow();
        for (HudBox box : boxes) {
            dx = Math.clamp(dx, -box.x(), Math.max(0, window.getScaledWidth() - box.w() - box.x()));
            dy = Math.clamp(dy, -box.y(), Math.max(0, window.getScaledHeight() - box.h() - box.y()));
        }
        for (HudBox box : boxes) box.move(box.x()+dx, box.y()+dy);
    }

    static void line(boolean vertical, boolean distribute) {
        var boxes = new ArrayList<>(movable());
        if (boxes.size() < 2) return;
        boxes.sort(Comparator.comparingInt(b -> vertical ? b.y() : b.x()));
        var window = MinecraftClient.getInstance().getWindow();
        int limit = vertical ? window.getScaledHeight() : window.getScaledWidth();
        int total = boxes.stream().mapToInt(b -> vertical ? b.h() : b.w()).sum();
        int gap = Math.clamp((limit-total)/(boxes.size()-1), 0, 6);
        if (distribute && total > limit) return;
        int pos = vertical ? boxes.getFirst().y() : boxes.getFirst().x();
        pos = Math.min(pos, limit - total - (boxes.size()-1)*gap);
        int edge = boxes.stream().mapToInt(b -> vertical ? b.x() : b.y()).min().orElse(0);
        for (HudBox b : boxes) {
            int along = distribute ? pos : vertical ? b.y() : b.x();
            b.move(vertical ? edge : along, vertical ? along : edge);
            pos += (vertical ? b.h() : b.w()) + gap;
        }
    }

    // Candidate corners are the screen edges and the free edges of already placed boxes.
    static int pack(boolean right, int inset) {
        var window = MinecraftClient.getInstance().getWindow();
        int width = window.getScaledWidth(), height = window.getScaledHeight();
        var placed = new ArrayList<HudBox>();
        var pending = new ArrayList<HudBox>();
        for (HudBox box : HudEditor.boxes()) {
            if (box.style().locked.get()) placed.add(box);
            else pending.add(box);
        }
        pending.sort(Comparator.comparingInt(HudBox::w).reversed());
        int skipped = 0;
        next: for (HudBox box : pending) {
            SortedSet<Integer> xs = new TreeSet<>(), ys = new TreeSet<>();
            xs.add(right ? width-6-box.w() : inset);
            ys.add(right ? 6 : 27);
            for (HudBox b : placed) {
                xs.add(right ? b.x()-8-box.w() : b.x()+b.w()+8);
                ys.add(b.y()+b.h()+8);
            }
            for (int x : right ? xs.reversed() : xs) for (int y : ys) {
                if (x < inset || x+box.w()>width-4 || y+box.h()>height-4) continue;
                if (placed.stream().anyMatch(b -> x < b.x()+b.w()+8 && x+box.w()+8 > b.x()
                        && y < b.y()+b.h()+8 && y+box.h()+8 > b.y())) continue;
                box.move(x,y);
                placed.add(HudBox.of(box.owner()));
                continue next;
            }
            placed.add(box);
            skipped++;
        }
        return skipped;
    }
}
