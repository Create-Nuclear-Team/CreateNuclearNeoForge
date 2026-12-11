package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.server.level.ServerLevel;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationCloud;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasManager;
import net.nuclearteam.createnuclear.foundation.telemetry.api.ITelemetryModule;
import net.nuclearteam.createnuclear.foundation.telemetry.api.RegisterTelemetryModule;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryCategory;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryContext;

import java.util.List;
import java.util.function.IntSupplier;

/**
 * Telemetry module {@value #ID}: radiation exposure of entities and radioactive gas sources, used to
 * balance the radiation effect (task 3 of TACHES_RADIATION_SOURCES.md).
 * <p>
 * Events come from the radiation code itself (exposure and damage through {@link RadiationTelemetry}, contagion
 * through {@link ContagionTelemetry}, gas through {@link GasTelemetry}), plus deaths and entities leaving their level
 * through {@link RadiationTelemetryEvents}; the module never iterates over the world. It only observes: no option changes the gameplay.
 * <p>
 * Never writes a player's name or UUID: tracked entities get an anonymous per-session label
 * ({@code player_1}), and the {@code PrivacyFilter} is only a safety net.
 * <p>
 * Options: {@code detail_limit_players}, {@code detail_limit_mobs}.
 * Discovered automatically through {@link RegisterTelemetryModule}: no manual registration.
 */
@RegisterTelemetryModule
public final class RadiationTelemetryModule implements ITelemetryModule {
    /** Module id, used for {@code createnuclear-telemetry-radiation.toml} and commands. */
    public static final String ID = "radiation";

    // Static: the registry creates a single instance, and the radiation code has no reference to it.
    /** Option {@code detail_limit_players}; replaced in {@link #defineOptions}. */
    private static volatile IntSupplier detailLimitPlayers = () -> 10;
    /** Option {@code detail_limit_mobs}; replaced in {@link #defineOptions}. */
    private static volatile IntSupplier detailLimitMobs = () -> 10;

    /** Called by the registry, once per game: a single instance, state is reset in onSessionStart. */
    public RadiationTelemetryModule() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String description() {
        return "Radiation exposure of entities and radioactive gas sources, for balancing.";
    }

    @Override
    public List<? extends TelemetryCategory> categories() {
        return List.of(RadiationCategory.values());
    }

    /** Declares {@code detail_limit_players} and {@code detail_limit_mobs}. */
    @Override
    public void defineOptions(Options options) {
        detailLimitPlayers = options.integer("detail_limit_players", 10, 0, 1000,
                "Maximum number of players tracked individually per session (anonymous labels such as player_1)."
                        + " Beyond it, new players only count in the aggregated counters (all_players).");
        detailLimitMobs = options.integer("detail_limit_mobs", 10, 0, 1000,
                "Maximum number of mobs tracked individually per session (anonymous labels such as mob_1)."
                        + " Beyond it, new mobs only count in the aggregated counters (all_mobs).");
    }

    /**
     * Forgets the labels of the previous session, then writes a {@code source present} event for each
     * gas source already in the world (one manager per dimension, not a world scan).
     */
    @Override
    public void onSessionStart(TelemetryContext context) {
        RadiationTelemetry.reset();
        for (ServerLevel level : context.server().getAllLevels()) {
            for (RadiationCloud cloud : RadiationGasManager.get(level).getSources()) {
                GasTelemetry.onSourcePresent(level, cloud);
            }
        }
    }

    /** Frees the labels: the UUID -> label map must not outlive the session. */
    @Override
    public void onSessionStop(TelemetryContext context) {
        RadiationTelemetry.reset();
    }

    /** @return the current value of {@code detail_limit_players} */
    public static int detailLimitPlayers() {
        return detailLimitPlayers.getAsInt();
    }

    /** @return the current value of {@code detail_limit_mobs} */
    public static int detailLimitMobs() {
        return detailLimitMobs.getAsInt();
    }
}
