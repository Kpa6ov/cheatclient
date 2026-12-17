package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.GalleryLibrary;
import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.gui.statistics.StatisticsCenterScreen;
import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

/** Gallery stores opaque links; only the active statistics snapshot may resolve one. */
public final class GalleryLinks {
    private GalleryLinks() {}

    private static CenterData.Snapshot last;
    private static boolean lastHistory;
    private static java.time.Instant lastBoundary;
    private static GalleryLibrary.FightLink lastActive;
    private static long revision;
    private static BattleIndex index = new BattleIndex(null, false, java.time.Instant.MAX);

    public static long battleRevision() {
        var current = Statistics.snapshot();
        boolean history = Statistics.galleryHistoryEnabled();
        var active = Statistics.galleryFight(MinecraftClient.getInstance());
        // Match the same local-day horizon as the Center's "all time" view after a clock/zone change.
        var zone = java.time.ZoneId.systemDefault();
        var end = java.time.LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
        boolean changed = last != current || lastHistory != history || !end.equals(lastBoundary);
        if (changed || !java.util.Objects.equals(active,lastActive)) {
            if (changed) index = new BattleIndex(current, history, end);
            lastBoundary = end;
            last = current;
            lastHistory = history;
            lastActive = active;
            revision++;
        }
        return revision;
    }

    public static String battleTitle(GalleryLibrary.Entry entry) {
        var item = resolve(entry);
        if (item == null) return active(entry) ? "Текущий бой" : null;
        if (item.opponents().isEmpty()) return "Сводка боя";
        var first = item.opponents().getFirst().name();
        int remaining = item.opponents().size() - 1;
        return "Бой с " + first + (remaining > 0 ? " +" + remaining : "");
    }

    public static String battleLabel(GalleryLibrary.Entry entry) {
        var item = resolve(entry);
        if (item == null) return active(entry) ? "Бой идёт" : null;
        String outcome = switch (item.outcome()) {
            case WIN -> "Победа";
            case LOSS -> "Поражение";
            case UNKNOWN -> "Исход не определён";
        };
        long seconds = Math.max(0, item.durationMs() / 1000), hours = seconds / 3600;
        String duration = hours > 0
                ? String.format(java.util.Locale.ROOT,"%d:%02d:%02d",hours,seconds/60%60,seconds%60)
                : String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
        return outcome + " · " + duration;
    }

    private static boolean active(GalleryLibrary.Entry entry) {
        return entry != null && entry.fight() != null && entry.fight().equals(lastActive);
    }

    public static boolean canOpenBattle(GalleryLibrary.Entry entry) { return resolve(entry) != null; }

    public static void openBattle(Screen parent, GalleryLibrary.Entry entry) {
        var client = MinecraftClient.getInstance();
        if (client == null || !client.isOnThread() || client.currentScreen != parent) return;
        battleRevision();
        var fight = resolve(entry);
        if (fight != null) client.setScreen(new StatisticsCenterScreen(parent, entry.fight().account().toString(),
                fight.server(), fight.id()));
    }

    private static CenterData.Fight resolve(GalleryLibrary.Entry entry) {
        // GalleryScreen refreshes the exact scope once before all of this frame's lookups.
        return index.resolve(entry == null ? null : entry.fight());
    }

    static CenterData.Fight resolve(CenterData.Snapshot snapshot, GalleryLibrary.FightLink link, boolean history) {
        return resolve(snapshot, link, history, java.time.Instant.MAX);
    }

    static CenterData.Fight resolve(CenterData.Snapshot snapshot, GalleryLibrary.FightLink link, boolean history,
                                    java.time.Instant end) {
        return new BattleIndex(snapshot,history,end).resolve(link);
    }

    private record FightKey(String server, String id) {}
    private static final class BattleIndex {
        private final String account;
        private final java.util.Map<FightKey,CenterData.Fight> rows;

        BattleIndex(CenterData.Snapshot snapshot, boolean history, java.time.Instant end) {
            if (!history || snapshot == null || !snapshot.available()) {
                account = "";
                rows = java.util.Map.of();
                return;
            }
            account = snapshot.accountId();
            var found = new java.util.HashMap<FightKey,CenterData.Fight>();
            for (var fight : snapshot.fights()) if (fight.start().isBefore(end))
                found.put(new FightKey(fight.server(),fight.id()), fight);
            rows = java.util.Map.copyOf(found);
        }

        CenterData.Fight resolve(GalleryLibrary.FightLink link) {
            if (link == null || !account.equals(link.account().toString())) return null;
            return rows.get(new FightKey(link.server(),link.fightId().toString()));
        }
    }
}
