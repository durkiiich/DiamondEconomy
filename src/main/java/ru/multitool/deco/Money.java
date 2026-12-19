package ru.multitool.deco;

/** Деньги в сотых алмаза: 100 = 1.00 ♦. Целые числа, чтобы не ловить ошибки округления. */
public final class Money {

    public static final long SCALE = 100;

    private Money() {
    }

    /** "7", "7.5", "7,5", "+2", "-1.25" → сотые. */
    public static long units(String raw) {
        if (raw == null) throw new NumberFormatException("empty");
        String value = raw.trim().replace(',', '.').replace(" ", "");
        if (value.isEmpty()) throw new NumberFormatException("empty");
        boolean negative = value.startsWith("-");
        if (value.startsWith("+") || value.startsWith("-")) value = value.substring(1);
        if (value.isEmpty()) throw new NumberFormatException("empty");

        int dot = value.indexOf('.');
        String whole = dot < 0 ? value : value.substring(0, dot);
        String fraction = dot < 0 ? "" : value.substring(dot + 1);
        if (whole.isEmpty() && fraction.isEmpty()) throw new NumberFormatException("empty");
        if (!whole.matches("\\d{0,15}") || !fraction.matches("\\d{0,15}")) {
            throw new NumberFormatException("not a number");
        }
        if (fraction.length() > 2) {
            if (fraction.length() > 2 && fraction.substring(2).chars().anyMatch(Character::isLetter)) {
                throw new NumberFormatException("not a number");
            }
            if (fraction.length() > 2) throw new NumberFormatException("too precise");
        }
        long total = (whole.isEmpty() ? 0 : Long.parseLong(whole)) * SCALE;
        long cents = fraction.isEmpty() ? 0 : Long.parseLong((fraction + "0").substring(0, 2));
        total += cents;
        if (total < 0) throw new NumberFormatException("overflow");
        return negative ? -total : total;
    }

    public static String fmt(long units) {
        return Txt.money(units);
    }
}
