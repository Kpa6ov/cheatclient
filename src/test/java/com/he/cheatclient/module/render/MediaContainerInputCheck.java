package com.he.cheatclient.module.render;

/** Exercise ownership of complete mouse gestures without a game, a helper or real input. */
public final class MediaContainerInputCheck {
    public static void main(String[] args) {
        var input = new MediaContainerInput();
        var other = new MediaContainerInput();
        for (int button : new int[]{0, 1, 2}) {
            require(!input.allowPress(button, true), "press through card");
            require(!input.allowDrag(button), "drag from card into inventory");
            require(other.allowRelease(button), "captured a different screen");
            require(!input.allowRelease(button), "released onto inventory");
            require(input.allowRelease(button), "consumed an unrelated release");

            require(input.allowPress(button, false), "blocked ordinary inventory press");
            require(input.allowDrag(button), "blocked inventory drag across card");
            require(input.allowRelease(button), "blocked inventory release over card");
        }
        require(!input.allowPress(0, true) && input.allowPress(1, false), "mixed buttons");
        require(input.allowRelease(1) && !input.allowRelease(0), "button identity");
        require(!input.allowPress(0, true) && !input.allowPress(1, true), "multiple captures");
        require(!input.allowRelease(1) && !input.allowDrag(0), "lost left capture");
        require(input.allowPress(0, false) && input.allowRelease(0), "stale capture after lost release");
        System.out.println("MediaContainerInputCheck: presses, drags, releases and button ownership passed");
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
