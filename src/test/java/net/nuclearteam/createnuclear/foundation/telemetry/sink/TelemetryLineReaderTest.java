package net.nuclearteam.createnuclear.foundation.telemetry.sink;

import net.minecraft.core.BlockPos;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryEvent;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of {@link TelemetryLineReader}: every line is written by the real {@link TelemetryFormat#line}, then
 * read back, so a change of the writer that the reader does not follow breaks here.
 * <p>
 * Plain JUnit, without starting the game. Run with {@code ./gradlew test}.
 */
class TelemetryLineReaderTest {
    /** A gas source, the longest subject layout. */
    private static final Subject SOURCE = new Subject("gas_source", "minecraft:overworld", new BlockPos(1, -2, 3));

    /** Writes an event with the real writer, then reads it back. */
    private static Line roundTrip(long tick, TelemetryLevel level, Subject subject, String message, Map<String, Object> attributes) {
        String text = TelemetryFormat.line(new TelemetryEvent(tick, 0, level, "radiation", "gas", subject, message, attributes));
        Line line = TelemetryLineReader.parse(text);
        assertNotNull(line, "parsed: " + text);
        return line;
    }

    /** Attributes in a fixed order; {@link Map#of} has none and refuses {@code null}. */
    private static Map<String, Object> attrs(Object... keyValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) out.put((String) keyValues[i], keyValues[i + 1]);
        return out;
    }

    @Test
    void readsEveryFieldBack() {
        Line line = roundTrip(1234, TelemetryLevel.WARN, SOURCE, "cloud status changed", attrs("from", "STABLE", "cells", 42));
        assertEquals(1234, line.tick());
        assertEquals("WARN", line.level());
        assertEquals("radiation", line.module());
        assertEquals("gas", line.category());
        assertEquals("gas_source@minecraft:overworld[1,-2,3]", line.subject());
        assertEquals("gas_source", line.subjectType());
        assertEquals("cloud status changed", line.message());
        assertEquals(List.of("from", "cells"), List.copyOf(line.attributes().keySet()), "attribute order");
        assertEquals("STABLE", line.text("from"));
        assertEquals(42, line.number("cells", -1));
    }

    @Test
    void subjectsWithoutPosition() {
        assertEquals("server", roundTrip(0, TelemetryLevel.INFO, Subject.SERVER, "config", Map.of()).subject());
        Line gas = roundTrip(0, TelemetryLevel.INFO, new Subject("gas", "minecraft:the_nether", null), "metrics", Map.of());
        assertEquals("gas@minecraft:the_nether", gas.subject());
        assertEquals("gas", gas.subjectType());
    }

    @Test
    void noAttributes() {
        Line line = roundTrip(5, TelemetryLevel.INFO, Subject.SERVER, "session stopped", Map.of());
        assertEquals("session stopped", line.message());
        assertTrue(line.attributes().isEmpty());
    }

    @Test
    void emptyMessage() {
        Line line = roundTrip(5, TelemetryLevel.INFO, Subject.SERVER, null, attrs("a", 1));
        assertEquals("", line.message());
        assertEquals("1", line.text("a"));
    }

    @Test
    void quotedAndEscapedValues() {
        Map<String, Object> values = attrs(
                "spaces", "two words",
                "comma", "a,b",
                "equals", "k=v",
                "braces", "{x}",
                "quote", "say \"hi\"",
                "backslash", "C:\\dir",
                "lines", "one\ntwo\tthree",
                "empty", "",
                "unicode", "déjà vu");
        Line line = roundTrip(1, TelemetryLevel.DEBUG, SOURCE, "escapes", values);
        values.forEach((key, value) -> assertEquals(value, line.text(key), key));
    }

    @Test
    void escapedMessage() {
        Line line = roundTrip(1, TelemetryLevel.INFO, Subject.SERVER, "a\\b\nc\td", attrs("k", 1));
        assertEquals("a\\b\nc\td", line.message());
    }

    @Test
    void messageEndingLikeABlockWithoutAttributes() {
        // Not a valid block: stays in the message
        Line line = roundTrip(1, TelemetryLevel.INFO, Subject.SERVER, "set {x}", Map.of());
        assertEquals("set {x}", line.message());
        assertTrue(line.attributes().isEmpty());
    }

    @Test
    void messageWithBraceAndAttributes() {
        Line line = roundTrip(1, TelemetryLevel.INFO, Subject.SERVER, "open { brace", attrs("k", "v"));
        assertEquals("open { brace", line.message());
        assertEquals("v", line.text("k"));
    }

    @Test
    void numbers() {
        Line line = roundTrip(1, TelemetryLevel.INFO, Subject.SERVER, "metrics", attrs(
                "int", 7,
                "long", 10_000_000_000L,
                "whole", 12.0,
                "decimal", 0.123456,
                "tiny", 1e-9,
                "negative", -3.5,
                "nan", Double.NaN,
                "inf", Double.POSITIVE_INFINITY,
                "minf", Double.NEGATIVE_INFINITY,
                "flag", true,
                "none", null,
                "text", "abc"));
        assertEquals(7, line.number("int", -1));
        assertEquals(10_000_000_000L, line.number("long", -1));
        assertEquals(12, line.number("whole", -1));
        // The writer keeps 4 decimal places
        assertEquals(0.1235, line.number("decimal", -1), 1e-12);
        assertEquals(1e-9, line.number("tiny", -1), 1e-21);
        assertEquals(-3.5, line.number("negative", -1));
        assertTrue(Double.isNaN(line.number("nan", -1)));
        assertEquals(Double.POSITIVE_INFINITY, line.number("inf", -1));
        assertEquals(Double.NEGATIVE_INFINITY, line.number("minf", -1));
        // Not numbers: the fallback
        assertEquals(-1, line.number("flag", -1));
        assertEquals(-1, line.number("none", -1));
        assertEquals(-1, line.number("text", -1));
        assertEquals(-1, line.number("missing", -1));
        assertEquals("null", line.text("none"));
        assertNull(line.text("missing"));
    }

    @Test
    void attributesCannotBeChanged() {
        Line line = roundTrip(1, TelemetryLevel.INFO, Subject.SERVER, "m", attrs("k", 1));
        assertThrows(UnsupportedOperationException.class, () -> line.attributes().put("k", "2"));
    }

    @Test
    void commentsAreNotEvents() {
        assertNull(TelemetryLineReader.parse(""));
        assertNull(TelemetryLineReader.parse("# CreateNuclear telemetry, format 1"));
        assertNull(TelemetryLineReader.parse("# truncated"));
        assertTrue(TelemetryLineReader.isComment("#"));
        assertFalse(TelemetryLineReader.isComment("[+0][INFO][a/b][server] m"));
    }

    @Test
    void malformedLines() {
        for (String bad : List.of(
                "not a line",
                "[+abc][INFO][a/b][server] m",
                "[+1][INFO]",
                "[+1][INFO][ab][server] m",
                "[+1][INFO][a/b][server]")) {
            assertThrows(IllegalArgumentException.class, () -> TelemetryLineReader.parse(bad), bad);
        }
    }
}
