package com.he.cheatclient.gui.crosshair;

/** Render inputs, independent of the live world so the editor can use the same path. */
public record CrosshairFrame(int accent, boolean target, boolean friend, double motion, double charge,
                             double hitAgeMs, double timeMs) {
}
