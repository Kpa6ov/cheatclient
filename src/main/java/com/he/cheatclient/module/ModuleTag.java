package com.he.cheatclient.module;

public enum ModuleTag {
    ATTACK("Attack"),
    DEFENSE("Defense"),
    MOVEMENT("Movement"),
    VISION("Vision"),
    WORLD("World"),
    UTILITY("Utility");

    public final String label;

    ModuleTag(String label) {
        this.label = label;
    }
}
