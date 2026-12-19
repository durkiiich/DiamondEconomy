package ru.multitool.deco;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import ru.multitool.deco.phone.Texture;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Цвета и склейка строк: "&7текст &bакцент" и {@link Texture} для названий предметов. */
public final class Txt {

    private Txt() {
    }

    public static final char SECTION = '\u00A7';

    /** Собирает строку с кодами & в компонент с настоящими цветами. */
    public static MutableComponent c(String raw) {
        return parse(raw, defaultFormatting());
    }

    /** Для названий и подсветки: без форматирования по умолчанию (серый текст не нужен). */
    public static MutableComponent raw(String raw) {
        return parse(raw, null);
    }

    /** Строка с кодами → компонент, где спецификация {@link Texture} старше кода. */
    public static MutableComponent styled(String raw, Texture texture) {
        return parseStyled(raw, texture);
    }

    private static ChatFormatting defaultFormatting() {
        return null;
    }

    public static String plain(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "");
    }

    private static MutableComponent parse(String raw, ChatFormatting base) {
        return parseStyled(raw, null);
    }

    private static MutableComponent parseStyled(String raw, Texture texture) {
        if (raw == null || raw.isEmpty()) return Component.literal("");
        List<Component> parts = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        ChatFormatting color = ChatFormatting.GRAY;
        boolean bold = false;
        boolean italic = false;
        boolean underlined = false;

        int i = 0;
        while (i < raw.length()) {
            char ch = raw.charAt(i);
            if ((ch == '&' || ch == SECTION) && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(i + 1));
                ChatFormatting format = ChatFormatting.getByCode(code);
                if (format != null) {
                    if (!buffer.isEmpty()) {
                        parts.add(apply(buffer.toString(), color, bold, italic, underlined));
                        buffer.setLength(0);
                    }
                    if (format == ChatFormatting.BOLD) bold = true;
                    else if (format == ChatFormatting.ITALIC) italic = true;
                    else if (format == ChatFormatting.UNDERLINE) underlined = true;
                    else if (format.isColor()) {
                        color = format;
                        bold = italic = underlined = false;
                    }
                    i += 2;
                    continue;
                }
                if (texture != null && (code == '1' || code == '2' || code == '3')) {
                    if (!buffer.isEmpty()) {
                        parts.add(apply(buffer.toString(), color, bold, italic, underlined));
                        buffer.setLength(0);
                    }
                    parts.add(specimenMark(code, texture));
                    i += 2;
                    continue;
                }
            }
            buffer.append(ch);
            i++;
        }
        if (!buffer.isEmpty()) parts.add(apply(buffer.toString(), color, bold, italic, underlined));

        MutableComponent out = Component.empty();
        for (Component part : parts) out.append(part);
        return out;
    }

    private static Component specimenMark(char code, Texture texture) {
        String symbol = switch (code) {
            case '1' -> "#";
            case '2' -> "№";
            default -> "★";
        };
        MutableComponent mark = Component.literal(symbol);
        Integer rgb = texture.color();
        if (rgb != null) mark.withStyle(Style.EMPTY.withColor(rgb));
        else mark.withStyle(ChatFormatting.WHITE);
        return mark;
    }

    private static Component apply(String text, ChatFormatting color, boolean bold, boolean italic,
                                   boolean underlined) {
        MutableComponent component = Component.literal(text);
        Style style = Style.EMPTY.withColor(color);
        if (bold) style = style.withBold(true);
        if (italic) style = style.withItalic(true);
        if (underlined) style = style.withUnderlined(true);
        return component.withStyle(style);
    }

    public static String money(long units) {
        long whole = units / Money.SCALE;
        long cents = Math.abs(units % Money.SCALE);
        return whole + String.format(Locale.ROOT, ".%02d", cents);
    }

    public static String b(long units) {
        return money(units) + " \u2666";
    }
}
