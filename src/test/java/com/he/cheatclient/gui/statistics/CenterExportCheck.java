package com.he.cheatclient.gui.statistics;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.Event;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Settings;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.Snapshot;
import com.he.cheatclient.gui.statistics.CenterData.View;
import com.he.cheatclient.gui.statistics.CenterExport.Phase;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Uses only a temporary profile, an injected picker, and synthetic records. No OS windows. */
public final class CenterExportCheck {
    private static final Instant NOW = Instant.parse("2026-12-17T05:23:00Z");
    private static final ZoneId ZONE = ZoneId.of("Europe/Moscow");
    private static final String ACCOUNT = "69ca9866-4220-4fa2-9f35-2d2816318351";
    private static final String NAME = "Яна; «Бой» \"28\"\r\nстрока";
    private static final String FORMULA = "\u00A0\uFEFF\u200B=1+1";
    private static final Side SELF = new Side(3, 5.5, 2, 0, 3, 0, false, false);
    private static final Side RIVAL = new Side(1, Double.NaN, 0, 4.5, 1, 0, false, true);
    private static final Counts COUNTS = new Counts(1, 0, 1, 0, 0, 1, 3, 5.5, 2, 0, 1, 0,
            2500, 1, 7, 3, 2, 2, 1, 4.5, 1, 1, 0, 1);
    private static int checks;

    private static final class Source implements CenterData.Source {
        volatile Snapshot data;
        Settings settings = Settings.defaults();
        Source(Snapshot snapshot) { data = snapshot; }
        @Override public Snapshot snapshot() { return data; }
        @Override public Settings settings() { return settings; }
        @Override public boolean settings(Settings next) { settings = next; return true; }
    }

    private static Fight fight(int i, String server, String name) {
        return new Fight("internal-id-" + i, NOW.minusSeconds(i), 2500, server, Outcome.WIN, SELF,
                List.of(new Opponent(ACCOUNT, name, Outcome.LOSS, RIVAL)),
                List.of(new Event(1000, "C:\\Private\\secret-token", "mine")), COUNTS);
    }

    private static Snapshot snapshot(String account, List<Fight> fights) {
        return new Snapshot(account, "private-user", true, 1, List.of("Сервер-1", "Сервер-2"), fights, List.of(), Map.of(), null);
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("Статистика 15 ");
        CenterData.Source original = CenterData.source();
        try {
            Path config = Files.createDirectories(dir.resolve("config"));
            List<Fight> fights = List.of(fight(0, "Сервер-1", NAME), fight(1, "Сервер-1", FORMULA),
                    fight(2, "Сервер-2", "скрытый"), fight(999999, "Сервер-1", "устарел"),
                    new Fight("group", NOW.minusSeconds(5), 10_000, "Сервер-1", Outcome.UNKNOWN, SELF,
                            List.of(new Opponent("a", "тёзка", Outcome.UNKNOWN, RIVAL),
                                    new Opponent("b", "тёзка", Outcome.UNKNOWN, RIVAL)), List.of()),
                    new Fight("missing", NOW.minusSeconds(6), -1, "Сервер-1", Outcome.UNKNOWN,
                            new Side(-1, Double.NaN, 0, Double.NaN, -1, -1, false, true), List.of(), List.of()));
            Source source = new Source(snapshot(ACCOUNT, fights));
            CenterData.bind(source);
            View view = CenterData.select(source.data, 7, "Сервер-1", NOW, ZONE);
            check(view.fights().size() == 4, "period and server filter");
            checkCodec(view);
            checkFiles(dir, config);
            checkController(dir, config, view, source);
            checkVolume();
            System.out.printf("CenterExportCheck PASS (%d assertions): UTF-8 CSV/JSON, scope, group, formula, "
                    + "privacy, local files, partial failure, cancel/confirm, profile switch, settings, large batch; picker simulated%n", checks);
        } finally {
            CenterData.bind(original);
            try (var paths = Files.walk(dir)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void checkCodec(View view) throws Exception {
        String json = encode(view, null, false), csv = encode(view, null, true);
        check(csv.startsWith("\uFEFFdate;") && csv.endsWith("\r\n"), "Excel UTF-8 and CRLF");
        JsonArray rows = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("battles");
        List<List<String>> sheet = parseCsv(csv);
        check(rows.size() == 4 && sheet.size() == 5, "one row per fight");
        for (String secret : List.of(ACCOUNT, "private-user", "secret-token", "C:\\", "internal-id", "устарел", "скрытый"))
            check(!csv.contains(secret) && !json.contains(secret), "no unrelated fields");
        List<String> columns = sheet.getFirst();
        for (int i = 0; i < rows.size(); i++) {
            var obj = rows.get(i).getAsJsonObject();
            check(columns.size() == obj.size() && sheet.get(i + 1).size() == columns.size(), "column parity");
            for (int j = 0; j < columns.size(); j++) {
                var cell = obj.get(columns.get(j));
                String value = cell.isJsonNull() ? "" : cell.isJsonPrimitive() ? cell.getAsString() : cell.toString();
                if (value.equals(FORMULA)) value = "'" + value;
                check(value.equals(sheet.get(i + 1).get(j)), "CSV/JSON parity " + columns.get(j));
            }
        }
        JsonObject first = rows.get(0).getAsJsonObject();
        check(NAME.equals(first.get("opponent").getAsString()), "Cyrillic quotes delimiter newline");
        check(first.get("date").getAsString().equals(NOW.toString()), "ISO instant");
        check(first.get("durationSeconds").getAsDouble() == 2.5, "subsecond duration");
        check(first.get("distance").getAsDouble() == 2.75 && first.get("enemyDistance").isJsonNull(), "weighted and unavailable distance");
        check(first.get("damage").getAsDouble() == 0 && first.get("takenApprox").getAsBoolean(), "zero distinct from missing");
        check(first.get("manualClicks").getAsLong() == 7 && first.get("both").getAsLong() == 1, "manual counts");
        JsonObject group = rows.get(2).getAsJsonObject();
        check(group.getAsJsonArray("opponents").size() == 2 && group.get("enemyHits").isJsonNull(), "group not reduced to first member");
        var groupCounts = new Counts(0,0,0,0,1,0,3,5.5,2,0,1,0,
                10000,1,7,3,2,2,1,9,2,2,0,1);
        Fight aggregate = new Fight("group-aggregate", NOW, 10000, "Сервер-1", Outcome.UNKNOWN, SELF,
                List.of(new Opponent("a","One",Outcome.UNKNOWN,RIVAL),
                        new Opponent("b","Two",Outcome.UNKNOWN,RIVAL)),List.of(),groupCounts);
        var selected=CenterData.select(snapshot(ACCOUNT,List.of(aggregate)),7,"Сервер-1",NOW,ZONE);
        var buffer=new java.io.StringWriter();
        CenterExportCodec.write(buffer,selected,null,false);
        JsonObject grouping=com.google.gson.JsonParser.parseString(buffer.toString()).getAsJsonObject()
                .getAsJsonArray("battles").get(0).getAsJsonObject();
        check(grouping.get("taken").getAsDouble()==9 && grouping.get("takenApprox").getAsBoolean(),
                "grouped damage retains approximate quality");
        JsonObject unknown = rows.get(3).getAsJsonObject();
        for (String field : List.of("hits", "combo", "damage", "totems", "durationSeconds", "miss", "noMiss", "deaths"))
            check(unknown.get(field).isJsonNull(), "missing " + field);
        for (String key : List.of("=", "+", "-", "@", "＝", "＋", "－", "＠", "\t", "\r", "\n"))
            for (String prefix : List.of("", " ", "\uFEFF", "\u2007", "\u200d", "\0", "\u00A0", "\u0301", "\u2066\t"))
                check(CenterExportCodec.formula(prefix + key + "1"), "formula defense");
        check(!CenterExportCodec.formula(NAME) && !CenterExportCodec.formula("1+2"), "non-formulas");
        String one = encode(view, view.fights().getFirst(), false);
        check(JsonParser.parseString(one).getAsJsonObject().getAsJsonArray("battles").size() == 1, "one chosen fight");
        reject(() -> encode(view, fight(0, "Сервер-1", NAME), false), "foreign row with same id");
        reject(() -> encode(view, view.fights().getFirst(), true), "no single CSV");
        View empty = CenterData.select(view.snapshot(), 7, "Другая площадка", NOW, ZONE);
        check(encode(empty, null, false).equals("{\"battles\":[]}"), "empty JSON");
        check(parseCsv(encode(empty, null, true)).size() == 1, "empty CSV with header");
        for (String privateValue : List.of("C:\\Private\\a.json", "user:secret@example.com", "/home/private",
                "token=abc", "key=private", ACCOUNT)) {
            var privateView = CenterData.select(snapshot(ACCOUNT, List.of(fight(0, privateValue, privateValue))), 0, "", NOW, ZONE);
            check(!encode(privateView, null, false).contains(privateValue), "defensive privacy: " + privateValue);
        }
    }

    private static void checkFiles(Path dir, Path config) throws Exception {
        Path old = Files.writeString(dir.resolve("Статистика.json"), "preserve");
        var target = CenterExportFiles.inspect(old, config);
        check(target.existed(), "existing");
        reject(() -> CenterExportFiles.write(target, false, out -> out.write("bad")), "confirmation required");
        reject(() -> CenterExportFiles.write(target, true, out -> {
            out.write("x".repeat(9000)); out.flush(); throw new IOException("injected partial");
        }), "partial failure");
        check(Files.readString(old).equals("preserve"), "no truncate after partial");
        reject(() -> CenterExportFiles.write(target, true, out -> out.write("bad"), () -> false), "cancel before commit");
        check(Files.readString(old).equals("preserve"), "no commit after cancel");
        CenterExportFiles.write(target, true, out -> out.write("updated"));
        check(Files.readString(old).equals("updated"), "confirmed replacement");
        reject(() -> CenterExportFiles.write(target, true, out -> out.write("stale")), "stale confirmation");
        Path raced = dir.resolve("raced.csv");
        var absent = CenterExportFiles.inspect(raced, config);
        reject(() -> CenterExportFiles.write(absent, false, out -> { out.write("our"); Files.writeString(raced, "foreign"); }),
                "late destination");
        check(Files.readString(raced).equals("foreign"), "new occupant intact");
        Path protectedFile = Files.writeString(Files.createDirectories(config.resolve("cheatclient/profiles")).resolve("P.json"), "profile");
        for (Path path : List.of(protectedFile, config.resolve("cheatclient.json"), config.resolve("cheatclient/hud/layout.json"),
                dir.resolve("missing/new.csv"), dir.resolve("bad.txt"), dir.resolve("NUL.json"), dir.resolve("../unsafe.json"),
                Path.of("relative.csv"))) reject(() -> CenterExportFiles.inspect(path, config), "reserved or invalid path");
        check(Files.readString(protectedFile).equals("profile"), "profile untouched");
        if (java.io.File.separatorChar == '\\') {
            reject(() -> CenterExportFiles.inspect(Path.of("\\\\invalid.example\\share\\export.json"), config), "UNC rejected locally");
            Files.setAttribute(old, "dos:readonly", true);
            try {
                reject(() -> CenterExportFiles.write(CenterExportFiles.inspect(old, config), true, out -> out.write("blocked")), "read-only destination");
                check(Files.readString(old).equals("updated"), "read-only file intact");
            } finally { Files.setAttribute(old, "dos:readonly", false); }
        }
        Path alias = dir.resolve("alias.json");
        try {
            Files.createLink(alias, protectedFile);
            reject(() -> CenterExportFiles.inspect(alias, config), "hardlink profile");
            check(Files.readString(protectedFile).equals("profile"), "alias intact");
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException unsupported) {
            System.out.println("Hardlinks unavailable on fixture filesystem: " + unsupported.getClass().getSimpleName());
        }
        try (var paths = Files.list(dir)) {
            check(paths.noneMatch(p -> p.toString().endsWith(".part")), "no partials");
        }
    }

    private static void checkController(Path dir, Path config, View view, Source source) throws Exception {
        Path json = dir.resolve("новый.json"), csv = dir.resolve("пустой.csv");
        AtomicReference<Path> selected = new AtomicReference<>();
        AtomicInteger picks = new AtomicInteger();
        Thread main = Thread.currentThread();
        var export = new CenterExport(asCsv -> {
            if (Thread.currentThread() == main) throw new IOException("picker on UI thread");
            picks.incrementAndGet();
            return selected.get();
        }, () -> config);
        export.cycle();
        check(source.settings().mode() == 2, "manual mode");
        export.cycle(); check(source.settings().mode() == 0, "auto mode");
        export.cycle(); check(source.settings().mode() == 1, "hybrid mode");
        source.settings(new Settings(0, 87, true, true));
        export.toggleHistory();
        check(source.settings().equals(new Settings(0,87,true,false)) && source.data.fights().size() == 6, "source shared; existing fights retained");
        export.toggleNotifications();
        check(source.settings().equals(new Settings(0,87,false,false)), "notification toggle");
        export.restore(); check(source.settings().equals(Settings.defaults()), "narrow reset");
        export.open(view, null); export.choose(false); await(export, Phase.CHOOSE);
        check(picks.get() == 1 && !Files.exists(json), "native cancellation");
        selected.set(json);
        export.choose(false); export.choose(false); await(export, Phase.DONE);
        check(picks.get() == 2 && Files.readString(json).equals(encode(view,null,false)), "single picker and frozen full scope");
        export.back();
        export.open(view, view.fights().getFirst()); export.choose(false); await(export, Phase.CONFIRM);
        export.back(); check(export.phase() == Phase.CHOOSE && Files.readString(json).equals(encode(view,null,false)), "declined overwrite");
        export.choose(false); await(export, Phase.CONFIRM);
        export.save(true); await(export, Phase.DONE);
        check(Files.readString(json).equals(encode(view,view.fights().getFirst(),false)), "confirmed single JSON");
        export.reset();
        selected.set(csv);
        export.open(CenterData.select(source.snapshot(), 7, "Нет", NOW, ZONE), null);
        export.choose(true); await(export, Phase.DONE);
        check(Files.readString(csv).startsWith("\uFEFFdate;") && Files.readString(csv).lines().count() == 1, "empty export");
        export.reset();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var late = new CountDownLatch(1);
        var cancelled = new CenterExport(asCsv -> {
            started.countDown();
            release.await(3, TimeUnit.SECONDS);
            late.countDown();
            return dir.resolve("late.json");
        }, () -> config);
        cancelled.open(view, null);
        cancelled.choose(false);
        check(started.await(3, TimeUnit.SECONDS), "background dialog started");
        cancelled.back();
        release.countDown();
        check(late.await(3, TimeUnit.SECONDS), "late callback");
        cancelled.poll(); check(!cancelled.active() && !Files.exists(dir.resolve("late.json")), "late result ignored");
        selected.set(json);
        export.open(view, null); export.choose(false); await(export, Phase.CONFIRM);
        var ticket = new CenterExport.Ticket(ACCOUNT);
        source.data = snapshot("other-account", List.of());
        export.save(true); export.poll();
        check(!ticket.beginCommit() && !export.active(), "no write after profile change");
        check(Files.readString(json).equals(encode(view,view.fights().getFirst(),false)), "stale export rejected");
        source.data = view.snapshot();
        var canceled = new CenterExport.Ticket(ACCOUNT);
        check(canceled.cancel() && !canceled.valid() && !canceled.beginCommit(), "cancel wins before final move");
        check(ticket.beginCommit() && !ticket.cancel() && !ticket.beginCommit(), "single winner at commit");
        selected.set(config.resolve("cheatclient.json"));
        export.open(view, null); export.choose(false); await(export, Phase.ERROR);
        check(!Files.exists(selected.get()), "chooser cannot overwrite client config");
    }

    private static void checkVolume() throws Exception {
        List<Fight> lots = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) lots.add(fight(i, "Сервер-1", "Игрок " + i));
        View all = CenterData.select(snapshot(ACCOUNT, lots), 0, "", NOW, ZONE);
        for (boolean csv : new boolean[]{true, false}) {
            AtomicInteger rows = new AtomicInteger();
            CenterExportCodec.write(Writer.nullWriter(), all, null, csv, () -> { rows.incrementAndGet(); return true; });
            check(rows.get() == lots.size(), "all 10k rows streamed");
        }
    }

    private static void await(CenterExport export, Phase state) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (export.phase() != state && System.nanoTime() < deadline) {
            export.poll();
            if (export.phase() == Phase.ERROR && state != Phase.ERROR) throw new AssertionError("export error before " + state);
            Thread.sleep(1);
        }
        check(export.phase() == state, "expected " + state + " got " + export.phase());
    }

    private static String encode(View view, Fight one, boolean csv) throws IOException {
        var out = new StringWriter();
        CenterExportCodec.write(out, view, one, csv);
        return out.toString();
    }

    private static List<List<String>> parseCsv(String text) {
        int start = text.indexOf("\r\n");
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList(text.substring(1, start).split(";")));
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = start + 2; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else quoted = !quoted;
            } else if (!quoted && (c == ';' || c == '\r')) {
                row.add(cell.toString()); cell.setLength(0);
                if (c == '\r') {
                    check(text.charAt(++i) == '\n', "CRLF");
                    rows.add(row); row = new ArrayList<>();
                }
            } else cell.append(c);
        }
        check(!quoted && row.isEmpty(), "complete CSV");
        return rows;
    }

    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void reject(Action action, String label) throws Exception {
        try { action.run(); } catch (IOException expected) { checks++; return; }
        throw new AssertionError("did not reject: " + label);
    }

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
}
