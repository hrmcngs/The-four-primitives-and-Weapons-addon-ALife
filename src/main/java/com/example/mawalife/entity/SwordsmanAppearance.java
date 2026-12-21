package com.example.mawalife.entity;

/** Small palettes keep individual differences subtle and client texture caching bounded. */
public final class SwordsmanAppearance {
    public static final int[] HAIR = {0x292725, 0x3B302A, 0x514036, 0x625044, 0x45454A, 0x726B62};
    public static final int[] EYES = {0x956A36, 0x687951, 0x637D89, 0x78727C, 0x5B493C};
    public static final int LENGTHS = 3;
    private SwordsmanAppearance() {}
    public static int clamp(int value, int count) { return Math.max(0, Math.min(count - 1, value)); }
    /** RGB input and output, preserving light/dark detail from the original hair. */
    public static int hairPixel(int original, int color) {
        double shade = .65 + (((original >> 16 & 255) + (original >> 8 & 255) + (original & 255)) / 3.0) / 85;
        int r = Math.min(255, (int)((color >> 16 & 255) * shade));
        int g = Math.min(255, (int)((color >> 8 & 255) * shade));
        int b = Math.min(255, (int)((color & 255) * shade));
        return r << 16 | g << 8 | b;
    }
    /** Explicit skin UV regions: never recolor skin, eyebrows, clothing or the eye whites. */
    public static boolean hairUv(int x, int y, int rgb) {
        boolean top = x >= 8 && x < 16 && y < 8;
        boolean sidesAndBack = y >= 8 && y < 16 && (x < 8 || x >= 16 && x < 32);
        boolean fringe = x >= 8 && x < 16 && y >= 8 && y <= 11;
        boolean sideLocks = y >= 11 && y < 16 && (x == 8 || x == 15);
        boolean corner = y == 11 && (x == 9 || x == 14);
        boolean sweptLock = x == 11 && y >= 11 && y <= 12;
        // Recolor only the dark hair pixels inside the UV mask.
        return (top || sidesAndBack || fringe || sideLocks || corner || sweptLock)
                && (rgb >> 16 & 255) < 110 && (rgb >> 8 & 255) < 110 && (rgb & 255) < 110;
    }
    public static boolean irisUv(int x, int y) { return (x == 10 || x == 13) && y == 14; }
}
