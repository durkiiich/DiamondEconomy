package ru.multitool.deco;

import java.util.LinkedHashMap;
import java.util.Map;

/** Мини-парсер YAML из Paper-плагина: секции, скаляры, комментарии. Списки пропускает. */
final class LegacyYaml {

    private LegacyYaml() {
    }

    static Map<String, String> parse(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        String[] lines = text.replace("\r\n", "\n").split("\n");
        String[] sections = new String[32];
        int[] indents = new int[32];
        int depth = 0;

        for (String raw : lines) {
            String line = stripComment(raw);
            if (line.isBlank()) continue;
            int indent = 0;
            while (indent < line.length() && line.charAt(indent) == ' ') indent++;
            String body = line.trim();
            if (body.startsWith("- ")) continue;

            int colon = body.indexOf(':');
            if (colon <= 0) continue;
            String key = body.substring(0, colon).trim();
            String value = body.substring(colon + 1).trim();

            while (depth > 0 && indents[depth - 1] >= indent) depth--;
            String path = key;
            if (depth > 0) path = sections[depth - 1] + "." + key;

            if (value.isEmpty()) {
                if (depth < sections.length) {
                    sections[depth] = path;
                    indents[depth] = indent;
                    depth++;
                }
                continue;
            }
            out.put(path, unquote(value));
        }
        return out;
    }

    private static String stripComment(String line) {
        boolean quoted = false;
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == quote) quoted = false;
            } else if (c == '"' || c == '\'') {
                quoted = true;
                quote = c;
            } else if (c == '#') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
