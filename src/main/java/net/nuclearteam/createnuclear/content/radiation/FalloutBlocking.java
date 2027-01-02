package net.nuclearteam.createnuclear.content.radiation;

import net.nuclearteam.createnuclear.api.radiation.IFalloutBlocking;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;

/**
 * Create Nuclear's own models for the walls in front of an explosion zone ({@link IFalloutBlocking}).
 * <p>
 * {@link #ACTIVE} is the one used by the game. To try the other one: change {@link #ACTIVE}, restart the game.
 * Developer setting, not in the config: the comment of {@code explosion_zone_wall_depth} describes
 * {@link #PROPORTIONAL}.
 */
public enum FalloutBlocking implements IFalloutBlocking {
    /**
     * The walls remove the same share of the rate everywhere in the zone: {@code rate × (strength − blocked) / strength}.
     * With a strength of 25, one stone block (13.8) removes 55%, two stop it.
     */
    PROPORTIONAL {
        @Override
        public double apply(double rate, double distance, int radius, double strength, double blocked) {
            if (strength <= 0) return 0;
            return rate * Math.max(0, strength - blocked) / strength;
        }
    },

    /**
     * Same model as the gas and the entity sources: the strength left acts as a weaker zone, with a radius shrunk in
     * the same proportion ({@code R' = radius × remaining / strength}). Behind a wall, the outer part of the zone
     * becomes fully safe: with a strength of 25, one stone block leaves nothing beyond 45% of the radius.
     */
    SHRINK {
        @Override
        public double apply(double rate, double distance, int radius, double strength, double blocked) {
            double remaining = strength - blocked;
            if (strength <= 0 || remaining <= 0) return 0;
            // R': same radius per point of strength as the zone, applied to the strength left
            double remainingRadius = radius * remaining / strength;
            return remaining * GasTuning.ACTIVE.proximity.at(distance, remainingRadius);
        }
    }
    ;

    /** Model used by the game. */
    public static final IFalloutBlocking ACTIVE = PROPORTIONAL;
}
