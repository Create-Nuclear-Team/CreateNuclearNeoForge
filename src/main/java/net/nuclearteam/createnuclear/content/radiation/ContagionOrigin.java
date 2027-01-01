package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.resources.ResourceLocation;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.api.radiation.IContagionOrigin;

import java.util.Locale;

/**
 * Create Nuclear's own contagion origins ({@code RadiationCapability.applyContactRate}, {@code applyEntityContagion}).
 * Only used by telemetry and the debug command ({@code /cn radiation info source}, last contact origin): every
 * origin behaves the same in game.
 * <p>
 * Other mods declare theirs through {@link IContagionOrigin}. Only internal code may test
 * {@code origin == ContagionOrigin.ENTITY}, the one origin with its own logic (carrier, chains, generation): an
 * origin from another mod is never {@code ==} to a constant of this enum.
 */
public enum ContagionOrigin implements IContagionOrigin {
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

    /** Built once: {@link #id()} is read on every application. */
    private final ResourceLocation id;

    ContagionOrigin() {
        // MOD_ID is a compile-time constant: no need to load CreateNuclear for it
        this.id = ResourceLocation.fromNamespaceAndPath(CreateNuclear.MOD_ID, name().toLowerCase(Locale.ROOT));
    }

    /** @return {@code createnuclear:<name in snake_case>}, for example {@code createnuclear:campfire} */
    @Override
    public ResourceLocation id() {
        return id;
    }
}
