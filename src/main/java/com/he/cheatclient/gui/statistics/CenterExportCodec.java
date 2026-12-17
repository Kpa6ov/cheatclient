package com.he.cheatclient.gui.statistics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.View;

import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** One whitelisted, streaming projection for both formats. No account IDs, fight IDs, UUIDs or raw event text. */
final class CenterExportCodec {
    private static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final List<String> FIELDS = List.of(
            "date", "server", "opponent", "result", "durationSeconds", "hits", "enemyHits",
            "distance", "distanceApprox", "enemyDistance", "enemyDistanceApprox", "damage", "damageApprox",
            "taken", "takenApprox", "combo", "enemyCombo", "totems", "enemyTotems", "kills", "deaths",
            "manualClicks", "manualHits", "miss", "noMiss", "fullCharge", "both", "opponents");
    private static final Pattern PRIVATE = Pattern.compile(
            "(?iu)[/\\\\]|[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}"
            + "|(?:password|passwd|secret|token|key|auth|bearer|session|cookie|пароль|токен)\\s*[:= ]"
            + "|[^\\s:]+:[^\\s@]+@");

    private CenterExportCodec() {}

    static void write(Writer out, View view, Fight one, boolean csv) throws IOException {
        write(out, view, one, csv, () -> true);
    }

    static void write(Writer out, View view, Fight one, boolean csv, BooleanSupplier valid) throws IOException {
        if (!view.snapshot().available() || (one != null && (csv || !contains(view, one))))
            throw new IOException("Запись недоступна");
        List<Fight> rows = one == null ? view.fights() : List.of(one);
        if (csv) {
            out.write('\uFEFF');
            out.write(String.join(";", FIELDS));
            out.write("\r\n");
        } else {
            out.write("{\"battles\":[");
        }
        int index = 0;
        for (Fight fight : rows) {
            if (!valid.getAsBoolean()) throw new IOException("Выгрузка отменена");
            JsonObject row = row(fight);
            if (csv) {
                for (int i = 0; i < FIELDS.size(); i++) {
                    if (i != 0) out.write(';');
                    JsonElement value = row.get(FIELDS.get(i));
                    String text = value.isJsonNull() ? "" : value.isJsonPrimitive() ? value.getAsString() : JSON.toJson(value);
                    out.write('"');
                    if (formula(text)) out.write('\'');
                    out.write(text.replace("\"", "\"\""));
                    out.write('"');
                }
                out.write("\r\n");
            } else {
                if (index != 0) out.write(',');
                JSON.toJson(row, out);
            }
            index++;
        }
        if (!csv) out.write("]}");
    }

    static boolean contains(View view, Fight one) {
        for (Fight f : view.fights()) if (f == one) return true;
        return false;
    }

    // Clients may strip whitespace, BOM, zero-width and control prefixes before interpreting formulas.
    static boolean formula(String text) {
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            if ("=+-@＝＋－＠\t\r\n".indexOf(c) >= 0) return true;
            if (!(Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.NON_SPACING_MARK))
                return false;
            i += Character.charCount(c);
        }
        return false;
    }

    private static String display(String value) {
        if (value == null || value.isBlank() || PRIVATE.matcher(value).find()) return null;
        return value.replace("\0", "");
    }

    private static String result(Outcome outcome) {
        return switch (outcome) {
            case WIN -> "Победа";
            case LOSS -> "Поражение";
            case UNKNOWN -> "Завершён";
        };
    }

    private static Long count(long n) { return n < 0 ? null : n; }
    private static Double measured(double n) { return n >= 0 && Double.isFinite(n) ? n : null; }
    private static Double distance(Side side) {
        return side == null || side.rangeCount() <= 0 ? null : measured(side.rangeSum() / side.rangeCount());
    }

    private static JsonObject row(Fight fight) {
        Side own = fight.self();
        Side enemy = fight.opponents().size() == 1 ? fight.opponents().getFirst().side() : null;
        Counts counts = fight.metrics();
        StringJoiner names = new StringJoiner(", ");
        JsonArray participants = new JsonArray();
        for (var opponent : fight.opponents()) {
            String name = display(opponent.name());
            if (name != null) names.add(name);
            Side side = opponent.side();
            JsonObject person = new JsonObject();
            person.addProperty("name", name);
            person.addProperty("result", result(opponent.outcome()));
            person.addProperty("hits", count(side.hits()));
            person.addProperty("distance", distance(side));
            person.addProperty("distanceApprox", distance(side) == null ? null : side.estimatedRange());
            person.addProperty("damage", measured(side.damage()));
            person.addProperty("damageApprox", measured(side.damage()) == null ? null : side.estimatedDamage());
            person.addProperty("combo", count(side.maxCombo()));
            person.addProperty("totems", count(side.totems()));
            participants.add(person);
        }

        JsonObject row = new JsonObject();
        row.addProperty("date", fight.start().toString());
        row.addProperty("server", display(fight.server()));
        row.addProperty("opponent", names.length() == 0 ? null : names.toString());
        row.addProperty("result", result(fight.outcome()));
        row.addProperty("durationSeconds", fight.durationMs() < 0 ? null : fight.durationMs() / 1000d);
        row.addProperty("hits", count(own.hits()));
        row.addProperty("enemyHits", enemy != null ? count(enemy.hits()) : counts == null ? null : count(counts.receivedHits()));
        row.addProperty("distance", distance(own));
        row.addProperty("distanceApprox", distance(own) == null ? null : own.estimatedRange());
        row.addProperty("enemyDistance", distance(enemy));
        row.addProperty("enemyDistanceApprox", distance(enemy) == null ? null : enemy.estimatedRange());
        row.addProperty("damage", measured(own.damage()));
        row.addProperty("damageApprox", measured(own.damage()) == null ? null : own.estimatedDamage());
        Double taken = enemy != null ? measured(enemy.damage()) : counts != null && counts.receivedDamageSamples() > 0
                ? measured(counts.receivedDamage()) : null;
        row.addProperty("taken", taken);
        // Group totals do not select one opponent. Preserve approximate quality from
        // any measured component; legacy aggregate-only records are conservative.
        boolean approximateTaken = enemy != null ? enemy.estimatedDamage()
                : fight.opponents().stream().noneMatch(o -> measured(o.side().damage()) != null)
                    || fight.opponents().stream().anyMatch(o -> measured(o.side().damage()) != null && o.side().estimatedDamage());
        row.addProperty("takenApprox", taken == null ? null : approximateTaken);
        row.addProperty("combo", count(own.maxCombo()));
        row.addProperty("enemyCombo", enemy == null ? null : count(enemy.maxCombo()));
        row.addProperty("totems", count(own.totems()));
        row.addProperty("enemyTotems", enemy != null ? count(enemy.totems()) : counts == null ? null : count(counts.enemyTotems()));
        row.addProperty("kills", counts == null ? null : count(counts.kills()));
        row.addProperty("deaths", counts == null ? null : count(counts.deaths()));
        row.addProperty("manualClicks", counts == null ? null : count(counts.manualClicks()));
        row.addProperty("manualHits", counts == null ? null : count(counts.manualHits()));
        row.addProperty("miss", counts == null ? null : count(counts.manualMisses()));
        row.addProperty("noMiss", counts == null ? null : count(counts.noMiss()));
        row.addProperty("fullCharge", counts == null ? null : count(counts.fullCharge()));
        row.addProperty("both", counts == null ? null : count(counts.both()));
        row.add("opponents", participants);
        return row;
    }
}
