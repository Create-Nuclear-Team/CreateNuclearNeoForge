package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.resources.ResourceLocation;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.ContagionOrigin;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static net.nuclearteam.createnuclear.content.radiation.telemetry.ContagionTelemetry.keyOf;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of {@link ContagionTelemetry#keyOf(ResourceLocation)}: the origin key used in the metric names
 * ({@code applied_<key>}, {@code started_<key>}) and in the {@code origin} / {@code last_origin} attributes.
 * <p>
 * Plain JUnit, without starting the game: {@code keyOf} only reads the id. Run with {@code ./gradlew test}.
 */
class ContagionTelemetryTest {
    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    /** Create Nuclear's own origins: the path alone, no namespace. */
    @Test
    void ownOriginGivesThePathAlone() {
        assertEquals("campfire", keyOf(id(CreateNuclear.MOD_ID, "campfire")));
    }

    /**
     * Every {@link ContagionOrigin} keeps the key it had before the origins became ids (the enum name in lower
     * case): sessions recorded before stay comparable, and the report reads the same metric names.
     */
    @Test
    void enumOriginsKeepTheirPreviousKeys() {
        for (ContagionOrigin origin : ContagionOrigin.values()) {
            assertEquals(origin.name().toLowerCase(Locale.ROOT), keyOf(origin.id()), origin.name());
        }
    }

    /** Another mod's origin: {@code <namespace>_<path>}, so it never mixes with Create Nuclear's. */
    @Test
    void otherModOriginIsPrefixedWithItsNamespace() {
        assertEquals("othermod_leak", keyOf(id("othermod", "leak")));
        assertNotEquals(keyOf(id(CreateNuclear.MOD_ID, "leak")), keyOf(id("othermod", "leak")));
    }

    /** Characters allowed in ids but not in a plain metric name ({@code /}, {@code .}, {@code -}) become {@code _}. */
    @Test
    void invalidCharactersBecomeUnderscores() {
        assertEquals("othermod_reactor_leak", keyOf(id("othermod", "reactor/leak")));
        assertEquals("othermod_reactor_leak", keyOf(id("othermod", "reactor.leak")));
        assertEquals("other_mod_reactor_leak", keyOf(id("other-mod", "reactor-leak")));
        assertEquals("a_b", keyOf(id(CreateNuclear.MOD_ID, "a/b")));
    }

    /**
     * Known and accepted limit: the {@code _} separator can map two different ids to the same key, and their
     * applications are then counted together. Rare in practice (it needs two mods whose namespace and path overlap).
     */
    @Test
    void separatorCollisionIsAccepted() {
        assertEquals(keyOf(id("a", "b_c")), keyOf(id("a_b", "c")));
    }
}
