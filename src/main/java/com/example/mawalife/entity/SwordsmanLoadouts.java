package com.example.mawalife.entity;

import java.util.List;

/** Weighted spawn equipment. Odachi stays excluded until its design is ready. */
public final class SwordsmanLoadouts {
    public enum Weapon { TANTO, KATANA, ODACHI }
    public record Loadout(Weapon main, Weapon off) {}
    private record Entry(Loadout loadout, int weight) {}
    private static final List<Entry> ENTRIES = List.of(
            new Entry(new Loadout(Weapon.TANTO, Weapon.TANTO), 30),
            new Entry(new Loadout(Weapon.KATANA, null), 30),
            new Entry(new Loadout(Weapon.KATANA, Weapon.TANTO), 15),
            new Entry(new Loadout(Weapon.TANTO, Weapon.KATANA), 15),
            new Entry(new Loadout(Weapon.TANTO, null), 5),
            new Entry(new Loadout(Weapon.KATANA, Weapon.KATANA), 5));
    public static final List<Loadout> PROFILES = ENTRIES.stream().map(Entry::loadout).toList();
    public static final int TOTAL_WEIGHT = ENTRIES.stream().mapToInt(Entry::weight).sum();
    private SwordsmanLoadouts() {}
    public static Loadout roll(int ticket) {
        if (ticket < 0 || ticket >= TOTAL_WEIGHT) throw new IllegalArgumentException("Invalid loadout ticket: " + ticket);
        for (Entry entry : ENTRIES) {
            if (ticket < entry.weight()) return entry.loadout();
            ticket -= entry.weight();
        }
        throw new AssertionError("Loadout weights do not cover ticket");
    }
    public static boolean allowed(Weapon main, Weapon off) {
        return main != null && main != Weapon.ODACHI && off != Weapon.ODACHI;
    }
}
