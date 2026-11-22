package com.he.cheatclient.util;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Names are matched case-insensitively; ignored by combat modules. */
public final class Friends {
    private static final Set<String> NAMES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    private Friends() {
    }

    public static boolean contains(String name) {
        return name != null && NAMES.contains(name);
    }

    public static boolean add(String name) {
        return NAMES.add(name);
    }

    public static boolean remove(String name) {
        return NAMES.remove(name);
    }

    public static List<String> all() {
        return List.copyOf(NAMES);
    }

    public static void setAll(Collection<String> names) {
        NAMES.clear();
        NAMES.addAll(names);
    }
}
