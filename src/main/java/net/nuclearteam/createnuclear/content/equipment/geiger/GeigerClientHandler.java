package net.nuclearteam.createnuclear.content.equipment.geiger;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNSoundEvents;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

/**
 * Client side of the Geiger counter: plays the clicks from the reading synced by {@link GeigerExposure}.
 * <p>
 * Like a real counter, each click is a random event: every tick, the number of clicks is drawn from a
 * Poisson law whose mean follows the reading. The rate rises continuously inside each tier
 * ({@code geiger_threshold_low/medium/high} in the server config), so the player hears the radiation
 * grow while walking toward a source. Silence when the reading is at or below {@code geiger_threshold_low}.
 * <p>
 * Everything is local, no sound packet: each client plays its own clicks, relative to the listener and
 * without attenuation, and the clicks of the nearby players who hold a detector, at their position.
 * This works because the {@code RADIATION} attachment is synced to every player tracking the holder,
 * so each client already knows the reading of the players around it.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID, value = Dist.CLIENT)
public final class GeigerClientHandler {
    /** Clicks per second at the start of the low, medium and high tiers, and at 100 %. Package-private for the unit tests. */
    static final double RATE_LOW = 1.0;
    static final double RATE_MEDIUM = 4.0;
    static final double RATE_HIGH = 12.0;
    static final double RATE_MAX = 25.0;
    /** Above this, extra clicks of the same tick merge into one louder click anyway. */
    private static final int MAX_CLICKS_PER_TICK = 3;
    /** Distance (in blocks) up to which the Geiger counter of another player can be heard. */
    private static final double HEARING_RANGE = 16.0;

    private static final RandomSource RANDOM = RandomSource.create();

    private GeigerClientHandler() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer localPlayer = mc.player;
        ClientLevel level = mc.level;
        if (localPlayer == null || level == null || mc.isPaused()) return;

        // Server config: synced to the client when joining a world
        CRadiation config = CNConfigs.server().radiation;
        if (!config.geigerEnabled.get()) return;

        float volume = CNConfigs.client().geigerVolume.getF();
        if (volume <= 0) return;

        for (Player player : level.players()) {
            boolean self = player == localPlayer;
            if (self) {
                // Without geiger_requires_item, the local player hears the radiation without any detector
                if (config.geigerRequiresItem.get() && !GeigerExposure.holdsDetector(player)) continue;
            } else {
                // Another player is only heard through a detector held in hand or worn in a Curios slot
                if (!GeigerExposure.holdsDetector(player) || player.distanceToSqr(localPlayer) > HEARING_RANGE * HEARING_RANGE) continue;
            }

            double rate = clicksPerSecond(player.getData(CNAttachmentTypes.RADIATION).getGeigerExposure(), config);
            if (rate <= 0) continue;

            int clicks = poisson(rate / 20.0);
            for (int i = 0; i < clicks; i++) {
                playClick(mc, player, self, volume);
            }
        }
    }

    /**
     * Reading -> click rate, with the tier thresholds of the server config
     * ({@code geiger_threshold_low/medium/high}). See {@link #clicksPerSecond(double, double, double, double)}.
     *
     * @param exposure reading, 0..100 %
     * @return clicks per second, 0 for silence
     */
    static double clicksPerSecond(double exposure, CRadiation config) {
        return clicksPerSecond(exposure, config.geigerThresholdLow.get(), config.geigerThresholdMedium.get(), config.geigerThresholdHigh.get());
    }

    /**
     * Reading -> click rate. Linear inside each tier, continuous from one tier to the next.
     * Kept apart from the config so that it can be unit tested ({@code GeigerClientHandlerTest}).
     * <p>
     * Thresholds in the wrong order are not rejected: the rate may then jump, but it stays in
     * 0..{@link #RATE_MAX} and never goes down when the reading rises.
     *
     * @param exposure reading, 0..100 %
     * @param low      start of the low tier: silence at or below it
     * @param medium   start of the medium tier
     * @param high     start of the high tier
     * @return clicks per second, 0 for silence
     */
    static double clicksPerSecond(double exposure, double low, double medium, double high) {
        if (exposure <= 0 || exposure <= low) return 0;
        if (exposure < medium) return Mth.lerp(progress(exposure, low, medium), RATE_LOW, RATE_MEDIUM);
        if (exposure < high) return Mth.lerp(progress(exposure, medium, high), RATE_MEDIUM, RATE_HIGH);
        return Mth.lerp(progress(exposure, high, 100.0), RATE_HIGH, RATE_MAX);
    }

    /** Position of {@code value} between {@code from} and {@code to}, 0..1 (1 if the range is empty). */
    private static double progress(double value, double from, double to) {
        if (to <= from) return 1.0;
        return Mth.clamp((value - from) / (to - from), 0.0, 1.0);
    }

    /** Poisson draw (Knuth), capped at {@link #MAX_CLICKS_PER_TICK}. The mean stays small (at most ~1.25). */
    private static int poisson(double mean) {
        double limit = Math.exp(-mean);
        double product = RANDOM.nextDouble();
        int count = 0;
        while (product > limit && count < MAX_CLICKS_PER_TICK) {
            count++;
            product *= RANDOM.nextDouble();
        }
        return count;
    }

    /**
     * @param self true for the local player's own counter: played relative to the listener, no attenuation.
     *             Otherwise played at the holder's position, fading with distance.
     */
    private static void playClick(Minecraft mc, Player holder, boolean self, float volume) {
        // Slight random volume and pitch so that the 3 variants never sound mechanical
        float clickVolume = volume * (0.8F + 0.2F * RANDOM.nextFloat());
        float pitch = 0.9F + 0.2F * RANDOM.nextFloat();
        mc.getSoundManager().play(new SimpleSoundInstance(
            CNSoundEvents.GEIGER_CLICK.getMainEvent().getLocation(), SoundSource.PLAYERS,
            clickVolume, pitch, RANDOM, false, 0,
            self ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR,
            self ? 0.0 : holder.getX(), self ? 0.0 : holder.getY(), self ? 0.0 : holder.getZ(),
            self
        ));
    }
}
