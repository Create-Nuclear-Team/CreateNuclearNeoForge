package net.nuclearteam.createnuclear.api.radiation;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Where a radiation contagion comes from: an irradiated entity, a contact source (uranium fluid, campfire, fan,
 * pipe leak) or a source added by another mod.
 * <p>
 * Only used by telemetry and the debug command: every origin behaves the same in game.
 * <p>
 * An addon can declare its origins in two ways:
 * <ul>
 *   <li>its own enum implementing this interface, one constant per origin;</li>
 *   <li>{@link #of(ResourceLocation)}, which returns a {@link Simple} record.</li>
 * </ul>
 * <b>Compare origins with {@link #id()}, never with {@code ==} or {@code equals}</b>: an enum constant and a
 * {@link Simple} with the same id are not equal.
 * <p>
 * The id must be stable: telemetry builds its metric names from it ({@code applied_<origin>} for Create Nuclear,
 * {@code applied_<mod>_<origin>} for another mod).
 */
public interface IContagionOrigin {
    /**
     * @return stable id of the origin, in the namespace of the mod that declares it (for example
     * {@code createnuclear:campfire})
     */
    ResourceLocation id();

    /**
     * Origin with no enum behind it, for a mod that does not want to declare its own.
     * <p>
     * Create it once and keep it in a constant: calling this on every application allocates a new record each time.
     *
     * @param id stable id of the origin, in the namespace of the calling mod
     * @return an origin with this id
     */
    static IContagionOrigin of(ResourceLocation id) {
        return new Simple(id);
    }

    /**
     * Origin given by {@link IContagionOrigin#of(ResourceLocation)}. Two {@code Simple} with the same id are equal,
     * but never equal to an enum constant with the same id: compare with {@link #id()}.
     *
     * @param id stable id of the origin
     */
    record Simple(ResourceLocation id) implements IContagionOrigin {
        /** @throws NullPointerException if {@code id} is {@code null} */
        public Simple {
            Objects.requireNonNull(id, "id");
        }
    }
}
