package com.paradoxplaza.prisonarchitect.patools;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Repairs repeated, identical Sprite declarations before the native parser reads them. */
final class MaterialDefinitionRepair {
    private MaterialDefinitionRepair() {}

    static byte[] repairNestedSprites(byte[] source) {
        String text = new String(source, StandardCharsets.ISO_8859_1);
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder output = null;
        int copied = 0;
        for (int i = 0; i < text.length(); ) {
            while (i < text.length() && space(text.charAt(i))) ++i;
            if (i == text.length()) break;
            int headerEnd = lineEnd(text, i);
            String kind = blockKind(text.substring(i, headerEnd));
            if (!"Sprite".equals(kind) && !"ToolbarSprite".equals(kind)) {
                i = headerEnd;
                continue;
            }
            int bodyEnd = bodyEnd(text, headerEnd);
            Map<String, String> values = spriteFields(text, headerEnd, bodyEnd);
            if (values == null) {
                i = bodyEnd;
                continue;
            }
            int cursor = bodyEnd;
            StringBuilder extras = new StringBuilder();
            boolean merged = false;
            while (cursor < text.length() && kind.equals(blockKind(text.substring(cursor, lineEnd(text, cursor))))) {
                merged = true;
                int duplicateStart = lineEnd(text, cursor);
                cursor = bodyEnd(text, duplicateStart);
                Map<String, String> more = spriteFields(text, duplicateStart, cursor);
                if (more == null) return null;
                for (Map.Entry<String, String> entry : more.entrySet()) {
                    String value = values.get(entry.getKey());
                    if (value == null) {
                        values.put(entry.getKey(), entry.getValue());
                        extras.append(entry.getValue());
                    } else if (!value.equals(entry.getValue())) {
                        // Different rectangles describe distinct sprites; leave the file alone.
                        return null;
                    }
                }
            }
            if (!merged) {
                i = bodyEnd;
                continue;
            }
            // The malformed run leaves its single END to close the enclosing object.
            if (output == null) output = new StringBuilder(text.length());
            output.append(text, copied, bodyEnd).append(extras).append("END").append(newline);
            copied = cursor;
            i = cursor;
        }
        if (output == null) return null;
        String contents = output.append(text, copied, text.length()).toString();
        return balanced(contents) ? contents.getBytes(StandardCharsets.ISO_8859_1) : null;
    }

    private static int lineEnd(String text, int start) {
        int end = text.indexOf('\n', start);
        return end < 0 ? text.length() : end + 1;
    }

    private static int bodyEnd(String text, int start) {
        int cursor = start;
        while (cursor < text.length()) {
            int end = lineEnd(text, cursor);
            if (isBoundary(text.substring(cursor, end))) break;
            cursor = end;
        }
        return cursor;
    }

    private static String blockKind(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith("BEGIN")) return null;
        String[] tokens = trimmed.split("\\s+", 3);
        return tokens.length == 2 && tokens[0].equals("BEGIN") ? tokens[1] : null;
    }

    private static boolean isBoundary(String line) {
        String trimmed = line.trim();
        return trimmed.equals("END") || trimmed.startsWith("BEGIN ") || trimmed.startsWith("BEGIN\t");
    }

    /* Map every "key value" line of one sprite block, rejecting repeated keys. */
    private static Map<String, String> spriteFields(String text, int start, int end) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (int cursor = start; cursor < end; ) {
            int next = lineEnd(text, cursor);
            String line = text.substring(cursor, next);
            cursor = next;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] tokens = trimmed.split("\\s+", 3);
            if (tokens.length < 2 || fields.putIfAbsent(tokens[0], line) != null) return null;
        }
        return fields;
    }

    private static boolean balanced(String text) {
        int depth = 0;
        for (int cursor = 0; cursor < text.length(); ) {
            if (space(text.charAt(cursor))) {
                ++cursor;
                continue;
            }
            int start = cursor++;
            while (cursor < text.length() && !space(text.charAt(cursor))) ++cursor;
            int size = cursor - start;
            if (size == 5 && text.regionMatches(start, "BEGIN", 0, 5)) {
                ++depth;
            } else if (size == 3 && text.regionMatches(start, "END", 0, 3)) {
                if (--depth < 0) return false;
            }
        }
        return depth == 0;
    }

    private static boolean space(char value) {
        return value == ' ' || (value >= '\t' && value <= '\r');
    }
}
