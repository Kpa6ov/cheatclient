package com.he.cheatclient.module;

public enum Category {
    COMBAT("Combat", 0xFFE05A5A),
    MOVEMENT("Movement", 0xFF5AA0E0),
    RENDER("Render", 0xFF6BD98A),
    WORLD("World", 0xFFE0C05A),
    MISC("Misc", 0xFFB06BE0),
    MULTIACC("Multiacc", 0xFF5AD1C8),
    EXTRAS("Extras", 0xFFF0A35A);

    public final String label;
    public final int color;

    Category(String label, int color) {
        this.label = label;
        this.color = color;
    }
}
