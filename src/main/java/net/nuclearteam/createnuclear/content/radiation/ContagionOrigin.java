package net.nuclearteam.createnuclear.content.radiation;

import java.util.Locale;

/**
 * Where a radiation contagion comes from ({@code RadiationCapability.applyContactRate}, {@code applyEntityContagion}).
 * Only used by telemetry and the debug command ({@code /cn radiation info source}, last contact origin): every
 * origin behaves the same in game.
 */
public enum ContagionOrigin {
    /** An irradiated entity nearby ({@link RadiationEffect}). */
    ENTITY,
    /** Being in uranium fluid ({@code CNFluids}). */
    URANIUM_FLUID,
    /** Standing in a lit enriching campfire. */
    CAMPFIRE,
    /** Caught in an enriching fan stream. */
    FAN,
    /** Next to an open pipe leaking a radioactive fluid ({@link RadiationEffectHandler}). */
    PIPE_LEAK;

    /** @return the snake_case id used in telemetry */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
