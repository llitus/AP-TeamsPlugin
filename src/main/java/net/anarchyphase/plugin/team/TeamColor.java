package net.anarchyphase.plugin.team;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.Locale;

public enum TeamColor {
    WHITE("White", NamedTextColor.WHITE),
    GRAY("Gray", NamedTextColor.GRAY),
    DARK_GRAY("Dark Gray", NamedTextColor.DARK_GRAY),
    BLACK("Black", NamedTextColor.BLACK),
    RED("Red", NamedTextColor.RED),
    DARK_RED("Dark Red", NamedTextColor.DARK_RED),
    GOLD("Gold", NamedTextColor.GOLD),
    YELLOW("Yellow", NamedTextColor.YELLOW),
    GREEN("Green", NamedTextColor.GREEN),
    DARK_GREEN("Dark Green", NamedTextColor.DARK_GREEN),
    AQUA("Aqua", NamedTextColor.AQUA),
    DARK_AQUA("Dark Aqua", NamedTextColor.DARK_AQUA),
    BLUE("Blue", NamedTextColor.BLUE),
    DARK_BLUE("Dark Blue", NamedTextColor.DARK_BLUE),
    LIGHT_PURPLE("Pink", NamedTextColor.LIGHT_PURPLE),
    DARK_PURPLE("Purple", NamedTextColor.DARK_PURPLE);

    private final String displayName;
    private final NamedTextColor textColor;

    TeamColor(String displayName, NamedTextColor textColor) {
        this.displayName = displayName;
        this.textColor = textColor;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor textColor() {
        return textColor;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static TeamColor fromId(String id) {
        if (id == null) return null;
        String normalized = id.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        for (TeamColor color : values()) {
            if (color.name().equals(normalized)) return color;
        }
        for (TeamColor color : values()) {
            if (color.displayName.replace(' ', '_').toUpperCase(Locale.ROOT).equals(normalized)) return color;
        }
        return null;
    }
}
