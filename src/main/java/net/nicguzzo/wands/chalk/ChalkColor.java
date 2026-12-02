package net.nicguzzo.wands.chalk;

/** The available chalk colors. IDs are part of the saved drawing format. */
public enum ChalkColor {
    WHITE(0, "white", 0xFFF9E8, 0xFFFFFF),
    YELLOW(1, "yellow", 0xFFE563, 0xFFE05B),
    LIGHT_BLUE(2, "light_blue", 0x86CBFF, 0x75C1FF),
    RED(3, "red", 0xFF8984, 0xFF7671),
    GREEN(4, "green", 0xA4E78F, 0x93DE7D),
    PURPLE(5, "purple", 0xD6A2FF, 0xCB90FB);

    private static final ChalkColor[] PALETTE = values();
    private final int id;
    private final String name;
    private final int pigment;
    private final int itemTint;

    ChalkColor(int id, String name, int pigment, int itemTint) {
        this.id = id;
        this.name = name;
        this.pigment = pigment;
        this.itemTint = itemTint;
    }

    public int id() { return id; }
    public String colorName() { return name; }
    public int pigment() { return pigment; }
    public int itemTint() { return itemTint; }

    public ChalkColor cycle(int steps) {
        return PALETTE[Math.floorMod(ordinal() + steps, PALETTE.length)];
    }

    public static ChalkColor fromId(int id) {
        for (ChalkColor color : PALETTE) {
            if (color.id == id) return color;
        }
        return WHITE;
    }

}
