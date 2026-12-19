package ru.multitool.deco.phone;

/** Цвета телефона: десятки, единицы, сотни — всё «специализация» сервера. */
public record Texture(int tens, int units, int hundreds) {

    public static final Texture DEFAULT = new Texture(0, 0, 0);

    private static final String[] TENS_NAMES = {
            "Обычное стекло", "ЗТ-шный телефон", "Тёмное стекло", "Радужное стекло", "Закалённый экран"
    };
    private static final String[] UNITS_NAMES = {
            "Без чехла", "Чехол светящийся", "Чехол аметистовый", "Чехол золотистый", "Чехол изумрудный"
    };
    private static final String[] HUNDREDS_NAMES = {
            "Без значка", "Значок тени", "Значок огня", "Значок воды", "Значок эндера"
    };
    private static final int[] TENS_COLORS = {
            0xC6C6C6, 0x5AD2FF, 0x1E1E23, 0xFF6BD6, 0x9FF3FF
    };
    private static final int[] UNITS_COLORS = {
            0x777777, 0x9CF5A8, 0x8A6BD6, 0xF6D65B, 0x2ABF6E
    };
    private static final int[] HUNDREDS_COLORS = {
            0x777777, 0x2A2A3A, 0xFF7A3A, 0x3A8CFF, 0x9B59F0
    };

    public Texture {
        tens = clamp(tens);
        units = clamp(units);
        hundreds = clamp(hundreds);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(4, value));
    }

    public Texture bumpTens(int delta) {
        return new Texture(Math.floorMod(tens + delta, 5), units, hundreds);
    }

    public Texture bumpUnits(int delta) {
        return new Texture(tens, Math.floorMod(units + delta, 5), hundreds);
    }

    public Texture bumpHundreds(int delta) {
        return new Texture(tens, units, Math.floorMod(hundreds + delta, 5));
    }

    public String tensName() {
        return TENS_NAMES[tens];
    }

    public String unitsName() {
        return UNITS_NAMES[units];
    }

    public String hundredsName() {
        return HUNDREDS_NAMES[hundreds];
    }

    /** Основной цвет блока телефона. */
    public Integer color() {
        return tens == 0 && units == 0 && hundreds == 0 ? null : TENS_COLORS[tens];
    }

    public int accent() {
        return UNITS_COLORS[units];
    }

    public int badge() {
        return HUNDREDS_COLORS[hundreds];
    }

    /** Ключ хранения в данных предмета. */
    public String encode() {
        return tens + "-" + units + "-" + hundreds;
    }

    public static Texture decode(String raw) {
        if (raw == null) return DEFAULT;
        String[] parts = raw.split("-");
        if (parts.length != 3) return DEFAULT;
        try {
            return new Texture(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]));
        } catch (NumberFormatException e) {
            return DEFAULT;
        }
    }
}
