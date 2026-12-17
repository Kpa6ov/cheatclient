package com.he.cheatclient.statistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import static com.he.cheatclient.statistics.DuelServerMessage.*;

/** Pure JDK tests; no game, live servers, logs, or account data. All names are test fixtures. */
public final class DuelServerMessageCheck {
    private static final String DEATH = "[ᴅᴜᴇʟs] Игрок Rival умер.";
    private static final String RESULT = "Игра окончена!\n - Победители: Player\n - Проигравшие: Rival";
    private static final Result WIN = new Result(Set.of("player"), Set.of("rival"));
    private static int checks;

    private static void equal(Object expected, Object actual, String label) {
        checks++;
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }

    private static void reject(String value) { equal(null, parse(value), "rejected: "+value); }

    public static void main(String[] args) {
        equal(null, account(null), "anonymous raw GameProfile has no key");
        equal(null, account(" Player "), "raw account keys never trim");
        equal(new Death("rival"), parse(DEATH), "separate death");
        equal(WIN, parse(RESULT), "complete win, no claim of kill");
        equal(new Result(Set.of("rival"), Set.of("player")), parse(RESULT.replace("Player", "TEMP")
                .replace("Rival", "PLAYER").replace("TEMP", "RivAL")), "loss without local death");
        equal(WIN, parse("Игра окончена!\r\n - Проигравшие:Rival\r\n - Победители: Player"), "labeled reverse");
        equal(WIN, parse("Игра окончена! - Победители: Player - Проигравшие: Rival"), "single component, one line");
        equal(WIN, parse(" \tИгра\u00a0окончена!\n\n -\tПобедители:\n Player\n - Проигравшие:\u202fRival \r\n"), "wrap/presentation spaces");
        var team = new Result(Set.of("rival","rival1","_test"), Set.of("player","player_1"));
        equal(team, parse("Игра окончена!\r\n - Победители: Rival, Rival1,\n _Test\n - Проигравшие: Player, Player_1"), "team exact names");
        equal(new Death("i_i9"), parse(DEATH.replace("Rival","I_i9")), "locale-independent ASCII case");
        equal(new Death("abcdefghijklmnop"), parse(DEATH.replace("Rival","Abcdefghijklmnop")), "16 ASCII");
        List<String> sixteen = new ArrayList<>();
        for (int i=0; i<16; i++) sixteen.add("p"+i);
        equal(new Result(Set.copyOf(sixteen),Set.of("rival")), parse(RESULT.replace("Player",String.join(", ",sixteen))), "16-player team");
        reject(RESULT.replace("Player",String.join(",",sixteen)+",p16"));

        for (String code : List.of("§0","§1","§2","§3","§4","§5","§6","§7","§8","§9","§a","§B",
                "§c","§D","§e","§F","§l","§M","§n","§O","§r","§x§a§B§1§2§0§F")) {
            for (int i=0; i<=DEATH.length(); i++)
                equal(new Death("rival"),parse(DEATH.substring(0,i)+code+DEATH.substring(i)), "death styled at "+i);
            for (int i=0; i<=RESULT.length(); i++)
                equal(WIN,parse(RESULT.substring(0,i)+code+RESULT.substring(i)), "result styled at "+i);
        }
        reject(null); reject(""); reject("[ᴅᴜᴇʟs] Игрок умер.");
        for (String v : List.of("Player: "+DEATH, "<Rival> "+RESULT, "Сервер: "+RESULT,
                "Игрок Rival умер.", "Победители: Player", RESULT+"\n[chat] Player: gg", DEATH+" "+DEATH,
                RESULT+"\n"+RESULT, DEATH+"\n"+RESULT, DEATH+"!", RESULT.replace("Игра окончена!",""),
                RESULT.replace("Победители","Проигравшие"), RESULT.replace("Проигравшие","foo"),
                RESULT.replace(" - Победители"," Победители"), RESULT.replace("Player",""),
                RESULT.replace("Player","Player,"), RESULT.replace("Rival","Rival,"),
                RESULT.replace("Player",",Player"), RESULT.replace("Player","Player,,Other"),
                RESULT.replace("Player","Player,PLAYER"), RESULT.replace("Rival","PLAYER"),
                RESULT.replace("Player","Player Rival"), RESULT.replace("Player","Player(1)"),
                RESULT.replace("Player","Player;Other"), DEATH.replace("Rival","Rival jr"),
                DEATH.replace("Rival","Rival!"), DEATH.replace("Rival","abcdefghijklmnopq"),
                DEATH.replace("Rival","Ｒival"), DEATH.replace("Rival","Rіval"),
                DEATH.replace("Rival","Kelly"), DEATH.replace("Rival","Rivаl"),
                DEATH.replace("Rival","Ri\u200bval"), DEATH.replace("Rival","Ri\u202eval"),
                DEATH.replace("Rival","Ri\u0000val"), DEATH.replace("Rival","Ri\nval"),
                DEATH.replace("Rival","Riv\u000b al"), DEATH.replace("Rival","Riv§q al"),
                "§k"+DEATH,"§x§a§b"+DEATH,"§x§0§0§0§0§0§g"+DEATH,"§"+DEATH,
                DEATH+"§","§X§A"+RESULT,RESULT+"\u2028",RESULT+"\u1680",
                RESULT+" ".repeat(MAX_CHARS))) reject(v);
        for (int n=0; n<DEATH.length(); n++) reject(DEATH.substring(0,n));
        for (int n=0; n<RESULT.indexOf("Rival")+1; n++) reject(RESULT.substring(0,n));

        // Single-event parsing is not a mutable accumulator. The same text from a second
        // channel is the same value; deduplication belongs to the battle/session context.
        for(int i=0;i<64;i++){
            boolean reverse=(i&1)==0;
            equal(reverse?WIN:new Death("rival"),parse(reverse?RESULT:DEATH),"order first");
            equal(reverse?new Death("rival"):WIN,parse(reverse?DEATH:RESULT),"order second");
        }
        Result r=(Result)parse(RESULT);
        boolean immutable=false;
        try {r.winners().add("other");} catch(UnsupportedOperationException expected){immutable=true;}
        equal(true,immutable,"immutable result");
        equal(WIN,parse(" ".repeat(MAX_CHARS-RESULT.length())+RESULT),"at input cap");
        reject(" ".repeat(MAX_CHARS-RESULT.length()+1)+RESULT);
        for (var c : List.of("\u0000","§q","\u200b","\u202e","\u200d")) {
            for (int i=0; i<=RESULT.length(); i++) reject(RESULT.substring(0,i)+c+RESULT.substring(i));
        }
        // Random unknown source text, with no possible approved header, must fail closed.
        var rng=new Random(944_977L);
        for(int i=0;i<2048;i++) {
            var b=new StringBuilder("not-system: ");
            for(int j=rng.nextInt(192); j>0;j--) b.append((char)rng.nextInt(65536));
            reject(b.toString());
        }
        System.out.printf("DuelServerMessageCheck PASS: %d assertions; separate death/result, exact teams, formatting, bounds, ambiguous and unrelated rejected.%n", checks);
    }
}
