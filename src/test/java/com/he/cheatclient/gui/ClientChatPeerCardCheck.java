package com.he.cheatclient.gui;

public final class ClientChatPeerCardCheck {
    private static void require(boolean actual, String why) {
        if (!actual) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        int cases = 0;
        for (int screen : new int[]{240, 480, 632, 960, 980}) {
            int panelL = (int) (screen * .77), panelR = screen - 7;
            for (int anchor : new int[]{0, 40, 100, 659, 999}) {
                var a = ClientChatPeerCard.place(panelL, panelR, anchor, 8, 320, 72, 56, screen, 660);
                require(a != null, "card disappeared");
                require(a.x() + a.w() + 8 == panelL && a.x() >= 0, "card overlaps rail");
                require(a.y() >= 0 && a.y() + a.h() <= 660, "vertical overflow");
                require(a.equals(ClientChatPeerCard.place(panelL, panelR, anchor, 8, 320, 72, 56, screen, 660)),
                        "unstable row-based placement");
                cases++;
            }
        }
        var flipped = ClientChatPeerCard.place(5, 65, 50, 8, 280, 50, 56, 400, 200);
        require(flipped != null && flipped.x() >= 73, "right fallback overlaps panel");
        String endpoint = "a".repeat(120) + ".example.org:25566";
        var lines = ClientChatPeerCard.wrap(endpoint, 29, String::length);
        require(String.join("", lines).equals(endpoint) && lines.getLast().endsWith(":25566"), "address lost");
        require(lines.stream().allMatch(line -> line.length() <= 29), "address overflow");
        require(ClientChatPeerCard.wrap("Время неизвестно", 18, String::length).size() == 1, "short detail wraps");
        System.out.println("ClientChatPeerCardCheck PASS: " + cases + " row/viewport combinations and full address");
    }
}
