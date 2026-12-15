package com.he.cheatclient.gui;

import java.util.List;
import java.util.stream.Collectors;
import static com.he.cheatclient.gui.ClientChatFormatting.*;

/** Deterministic parser, wire, and glyph-boundary checks, without a game/network. */
public final class ClientChatFormattingCheck {
    private static void expect(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }

    private static String plain(List<Run> runs) {
        return runs.stream().map(Run::text).collect(Collectors.joining());
    }

    public static void main(String[] args) {
        for (int i = 0; i < COLORS.length(); i++) {
            String prefix = "&" + COLORS.charAt(i);
            Style s = restored(prefix.toUpperCase(java.util.Locale.ROOT));
            expect(s.color() == i && s.prefix().equals(prefix), "color " + prefix);
            expect(s.toggle(COLORS.charAt(i)).equals(DEFAULT), "deselect");
        }
        List<Run> mixed = parse("&A&LТекст&r и &O&N&eслово &g &&a &&&F🌿&");
        expect(plain(mixed).equals("Текст и слово &g &a &🌿&"), "escaped / unknown");
        expect(mixed.getFirst().style().equals(restored("&a&l")), "inline bold green");
        expect(mixed.get(1).style().equals(DEFAULT), "reset");
        expect(mixed.get(2).style().equals(restored("&e")), "color clears formats");
        expect(plain(parse("&K &Z &? && &&&& &")).equals("&K &Z &? & && &"), "safe alphabet");
        String untrusted = "/say <a> {\"clickEvent\":{\"action\":\"run_command\"}} https://example.invalid/";
        expect(plain(parse(untrusted)).equals(untrusted), "data never interpreted");
        Style saved = DEFAULT.toggle('l').toggle('k').toggle('o').toggle('n').toggle('m').toggle('f');
        expect(saved.prefix().equals("&f&k&l&m&n&o"), "button order");
        expect(restored(saved.prefix()).equals(saved), "restore");
        expect(saved.toggle('r').equals(DEFAULT), "explicit reset");
        expect(restored("&cnot-code").equals(DEFAULT), "corrupt preference");
        expect(wire(saved,"&rТолько тут").equals(saved.prefix()+"&rТолько тут"), "manual scope");
        expect(parse(wire(saved,"Следующее")).getFirst().style().equals(saved), "next message");
        expect(parse("другой автор").getFirst().style().equals(DEFAULT), "no style leaked");
        expect(wire(saved," &K&r ") == null, "skip invisible");
        expect(wire(DEFAULT," && ").equals("&&"), "escape stays encoded");
        expect(wire(DEFAULT,"slot\u202Eabc") == null, "reject bidi control");
        expect(wire(DEFAULT,"\uDFFF") == null, "reject broken pair");
        expect(wire(DEFAULT,"bad\nline") == null, "reject multiline paste");
        String exact = "я".repeat(242) + "🙂";
        expect(wire(saved,exact).length() == LIMIT, "exact Unicode boundary");
        expect(wire(saved,exact + "&") == null, "overflow rejected");
        expect(wire(saved,"а".repeat(243) + "&&") == null, "whole escape required");
        expect(wire(DEFAULT,"а".repeat(256)).length() == LIMIT, "unstyled limit");
        Measure m = (text, style) -> text.codePointCount(0, text.length()) * (style.has('l') ? 2 : 1);
        String text = "&AПривет! &L😎—мир&&&Oтест&nвставка&r /help &q";
        for (int width = 2; width <= 64; width++) {
            List<Row> rows = wrap(parse(text), width, m);
            String joined = rows.stream().map(row -> plain(row.runs())).collect(Collectors.joining());
            expect(joined.equals(plain(parse(text))), "wrap loss " + width);
            for (Row row : rows) {
                int w = 0;
                for (Run run : row.runs()) {
                    w += m.width(run.text(), run.style());
                    expect(!Character.isHighSurrogate(run.text().charAt(run.text().length()-1)), "surrogate");
                }
                expect(w <= width, "row too wide " + width);
            }
        }
        List<Row> rows = wrap(parse("&nраз\nдва\n\nтри"), 50, m);
        expect(rows.size() == 4 && rows.get(2).runs().isEmpty()
            && rows.get(3).runs().getFirst().style().has('n'), "explicit line breaks");
        System.out.println("ClientChatFormattingCheck PASS: 16 colors, 5 effects, escaping, scope, prefix, Unicode and 63 wrap widths");
    }
}
