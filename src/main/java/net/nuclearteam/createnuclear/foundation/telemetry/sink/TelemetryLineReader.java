package net.nuclearteam.createnuclear.foundation.telemetry.sink;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads back the lines written by {@link TelemetryFormat#line}: the inverse of that layout.
 * <pre>
 * [+tick][LEVEL][module/category][subject] message {key=value, ...}
 * </pre>
 * <ul>
 *   <li>the subject never contains a space ({@code type}, {@code type@dimension} or {@code type@dimension[x,y,z]});</li>
 *   <li>the attribute block, when present, ends the line: it starts at the first {@code " {"} after which the
 *       rest of the line reads as one complete block. A message that itself ends with such a block cannot be told
 *       apart from it; no message does;</li>
 *   <li>values are returned as text, unescaped ({@code \\}, {@code \n}, {@code \t}, and {@code \"} inside quotes).
 *       A {@code null} value comes back as the text {@code null}, as written; decimals keep the 4 places of the
 *       writer.</li>
 * </ul>
 * Lines starting with {@code #} (header, truncation mark) and empty lines are not events.
 * <p>
 * Plain Java, no Minecraft class: the telemetry report uses it outside the game. Stateless and thread-safe.
 */
public final class TelemetryLineReader {
    private TelemetryLineReader() {}

    /**
     * One event read back from a line.
     *
     * @param tick       server ticks since the session started
     * @param level      level name, e.g. {@code INFO}
     * @param module     id of the module that emitted the event
     * @param category   category id, e.g. {@code metrics}
     * @param subject    subject as written, e.g. {@code gas_source@minecraft:overworld[1,2,3]}
     * @param message    unescaped message, possibly empty
     * @param attributes unescaped values as text, in line order; stored as an unmodifiable copy
     */
    public record Line(long tick, String level, String module, String category, String subject, String message, Map<String, String> attributes) {
        public Line {
            attributes = Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
        }

        /** Subject type, the part before {@code @}: {@code gas_source} for {@code gas_source@minecraft:overworld[1,2,3]}. */
        public String subjectType() {
            int at = subject.indexOf('@');
            return at < 0 ? subject : subject.substring(0, at);
        }

        /**
         * Text value of an attribute.
         *
         * @return the value, or {@code null} if the line has no such attribute
         */
        public String text(String key) {
            return attributes.get(key);
        }

        /**
         * Numeric value of an attribute.
         *
         * @param fallback returned when the attribute is missing or not a number ({@code null}, text, boolean)
         * @return the value; {@code NaN}, {@code inf} and {@code -inf} are read as written
         */
        public double number(String key, double fallback) {
            String value = attributes.get(key);
            return value == null ? fallback : TelemetryLineReader.number(value, fallback);
        }
    }

    /**
     * Tells the lines that are not events: empty, or starting with {@code #}.
     *
     * @param line one line of the file, without line terminator
     */
    public static boolean isComment(String line) {
        return line.isEmpty() || line.charAt(0) == '#';
    }

    /**
     * Reads one line.
     *
     * @param line one line of the file, without line terminator
     * @return the event, or {@code null} for a comment line ({@link #isComment})
     * @throws IllegalArgumentException if the line does not follow the layout
     */
    public static Line parse(String line) {
        if (isComment(line)) return null;
        if (!line.startsWith("[+")) throw malformed(line, "no [+tick]");

        int end = line.indexOf("][", 2);
        if (end < 0) throw malformed(line, "no level");
        long tick;
        try {
            tick = Long.parseLong(line.substring(2, end));
        } catch (NumberFormatException e) {
            throw malformed(line, "bad tick");
        }

        int start = end + 2;
        end = line.indexOf("][", start);
        if (end < 0) throw malformed(line, "no module/category");
        String level = line.substring(start, end);

        start = end + 2;
        end = line.indexOf("][", start);
        if (end < 0) throw malformed(line, "no subject");
        String source = line.substring(start, end);
        int slash = source.indexOf('/');
        if (slash < 0) throw malformed(line, "no / between module and category");

        // The subject has no space: it ends at the first space, which follows its closing bracket
        start = end + 2;
        int space = line.indexOf(' ', start);
        if (space < 0 || space == start || line.charAt(space - 1) != ']') throw malformed(line, "no subject end");
        String subject = line.substring(start, space - 1);

        String rest = line.substring(space + 1);
        String message = rest;
        Map<String, String> attributes = Map.of();
        if (rest.endsWith("}")) {
            for (int i = rest.indexOf(" {"); i >= 0; i = rest.indexOf(" {", i + 1)) {
                Map<String, String> block = attributes(rest.substring(i + 1));
                if (block != null) {
                    message = rest.substring(0, i);
                    attributes = block;
                    break;
                }
            }
        }
        return new Line(tick, level, source.substring(0, slash), source.substring(slash + 1), subject,
                unescape(message, false), attributes);
    }

    /**
     * Reads a number written by {@link TelemetryFormat#value}.
     *
     * @param fallback returned for anything that is not a number
     */
    public static double number(String value, double fallback) {
        switch (value) {
            case "NaN": return Double.NaN;
            case "inf": return Double.POSITIVE_INFINITY;
            case "-inf": return Double.NEGATIVE_INFINITY;
            default:
                try {
                    return Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    return fallback;
                }
        }
    }

    /**
     * Reads a complete attribute block, from <code>{</code> to the final <code>}</code>.
     *
     * @return the attributes, or {@code null} if {@code block} is not exactly one block
     */
    private static Map<String, String> attributes(String block) {
        int length = block.length();
        if (length < 2 || block.charAt(0) != '{' || block.charAt(length - 1) != '}') return null;
        Map<String, String> out = new LinkedHashMap<>();
        if (length == 2) return out;

        int i = 1;
        while (true) {
            int eq = block.indexOf('=', i);
            if (eq < 0) return null;
            String key = block.substring(i, eq);
            if (!isKey(key)) return null;
            i = eq + 1;

            String value;
            if (i < length && block.charAt(i) == '"') {
                StringBuilder b = new StringBuilder();
                i++;
                boolean closed = false;
                while (i < length) {
                    char c = block.charAt(i);
                    if (c == '\\' && i + 1 < length) {
                        appendEscape(b, block.charAt(i + 1), true);
                        i += 2;
                    } else if (c == '"') {
                        i++;
                        closed = true;
                        break;
                    } else {
                        b.append(c);
                        i++;
                    }
                }
                if (!closed) return null;
                value = b.toString();
            } else {
                // An unquoted value has no space, comma, brace, equals sign or quote
                int j = i;
                while (j < length && block.charAt(j) != ',' && block.charAt(j) != '}') j++;
                if (j >= length || j == i) return null;
                value = unescape(block.substring(i, j), false);
                i = j;
            }
            out.put(key, value);

            if (i >= length) return null;
            char c = block.charAt(i);
            if (c == '}') return i == length - 1 ? out : null;
            if (c != ',' || i + 1 >= length || block.charAt(i + 1) != ' ') return null;
            i += 2;
        }
    }

    /** A key as written by the modules: not empty, none of the characters used by the layout. */
    private static boolean isKey(String key) {
        return !key.isEmpty() && key.chars().noneMatch(c -> c == ' ' || c == ',' || c == '=' || c == '{' || c == '}' || c == '"');
    }

    /** Undoes the one-line escaping of the writer; {@code quoted} also turns {@code \"} back into {@code "}. */
    private static String unescape(String s, boolean quoted) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                appendEscape(b, s.charAt(++i), quoted);
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** Appends the character escaped by {@code \}; an unknown escape is kept as written. */
    private static void appendEscape(StringBuilder b, char escaped, boolean quoted) {
        switch (escaped) {
            case '\\' -> b.append('\\');
            case 'n' -> b.append('\n');
            case 't' -> b.append('\t');
            case '"' -> b.append(quoted ? "\"" : "\\\"");
            default -> b.append('\\').append(escaped);
        }
    }

    private static IllegalArgumentException malformed(String line, String reason) {
        return new IllegalArgumentException("Malformed telemetry line (" + reason + "): " + line);
    }
}
