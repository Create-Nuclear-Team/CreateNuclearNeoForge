package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryCategory;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;

import java.util.Locale;

/**
 * Categories of the {@value RadiationTelemetryModule#ID} telemetry module. Each gets a {@code level_<id>}
 * line in {@code createnuclear-telemetry-radiation.toml}; all record {@code INFO} and above by default.
 * <p>
 * {@code health} and {@code metrics} are added automatically by the registry: do not declare them here.
 * Ids never change once published (players' configs would no longer match).
 */
public enum RadiationCategory implements TelemetryCategory {
    /** Radiation level changes, end of irradiations and dose packets, with the accumulated dose and the rates. Never a player's name or UUID. */
    EXPOSURE(TelemetryLevel.INFO, "Radiation level changes, end of irradiations and dose packets, with the accumulated dose and the rates (never player names)."),
    /** Gas sources added, removed or changed; cloud details at DEBUG. */
    GAS(TelemetryLevel.INFO, "Gas sources added, removed or changed; cloud details (DEBUG)."),
    /** Contagion episodes started and ended (origin, carrier, cap, chain); applications during an episode are only counted. */
    CONTAGION(TelemetryLevel.INFO, "Contagion episodes started and ended (origin, carrier, cap, chain); applications during an episode are only counted."),
    /** Deaths of irradiated entities (cause, dose, level, irradiation length); radiation damage is only counted. */
    CONSEQUENCE(TelemetryLevel.INFO, "Deaths of irradiated entities (cause, dose, level, irradiation length); radiation damage is only counted.");

    private final TelemetryLevel defaultLevel;
    private final String description;

    RadiationCategory(TelemetryLevel defaultLevel, String description) {
        this.defaultLevel = defaultLevel;
        this.description = description;
    }

    /** @return the snake_case id, derived from the constant name */
    @Override
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Override
    public TelemetryLevel defaultLevel() {
        return defaultLevel;
    }

    @Override
    public String description() {
        return description;
    }
}
