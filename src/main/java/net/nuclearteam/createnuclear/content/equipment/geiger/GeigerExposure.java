package net.nuclearteam.createnuclear.content.equipment.geiger;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNTags.CNItemTags;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.compat.Mods;
import net.nuclearteam.createnuclear.compat.curios.CuriosCompat;
import net.nuclearteam.createnuclear.content.radiation.BiomeRadiation;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

/**
 * Server side of the Geiger counter: computes what the counter reads for each player and syncs it
 * through the {@code RADIATION} attachment. {@link GeigerClientHandler} plays the clicks from it.
 * <p>
 * The reading is the <b>rate</b> of the environment, before resistance: a detector measures the radiation
 * around the player, so it keeps clicking in an anti-radiation suit. Sources: the radiation gas and the
 * place (explosion zone or irradiated biome, see {@link BiomeRadiation}), plus inventory items when
 * {@code geiger_counts_items} is on, with the same rate factors as the accumulated dose
 * ({@code biome_rate_factor}, {@code item_rate_factor}). The rate is read as a percentage of
 * the reference rate (0..100 %, see {@link RadiationGasExposure#exposurePercent}).
 * <p>
 * With {@code geiger_requires_item}, the reading is 0 unless a detector is held in either hand or worn
 * in a Curios slot (see {@link #holdsDetector}): no sync traffic for players who do not use the counter, and nearby players only hear an actual device.
 * <p>
 * Kept apart from {@link RadiationCapability#tickRadiation}, which skips immune players: the counter
 * still has to work for them.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class GeigerExposure {
    /** Smallest change of the reading (in %) worth a sync packet. Starting and stopping are always synced. */
    private static final float SYNC_THRESHOLD = 0.5F;

    private GeigerExposure() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        RadiationCapability cap = player.getData(CNAttachmentTypes.RADIATION);
        float reading = (float) compute(player, cap);
        float synced = cap.getGeigerExposure();

        if (reading == synced) return;
        boolean startsOrStops = (reading > 0) != (synced > 0);
        if (!startsOrStops && Math.abs(reading - synced) < SYNC_THRESHOLD) return;

        cap.setGeigerExposure(reading);
        player.syncData(CNAttachmentTypes.RADIATION);
    }

    /**
     * True if the player has an item of the {@code createnuclear:geiger_detectors} tag in either hand,
     * or in any Curios slot when Curios is installed.
     */
    public static boolean holdsDetector(Player player) {
        return player.getMainHandItem().is(CNItemTags.GEIGER_DETECTORS.tag)
            || player.getOffhandItem().is(CNItemTags.GEIGER_DETECTORS.tag)
            || (Mods.CURIOS.isLoaded() && CuriosCompat.isEquipped(player, CNItemTags.GEIGER_DETECTORS.tag))
            ;
    }

    /**
     * @return what the Geiger counter reads for this player, 0..100 %
     */
    private static double compute(ServerPlayer player, RadiationCapability cap) {
        CRadiation config = CNConfigs.server().radiation;
        if (!config.geigerEnabled.get() || !config.enabledItemRadiation.get() || player.isSpectator()) return 0;
        if (config.geigerRequiresItem.get() && !holdsDetector(player)) return 0;

        ServerLevel level = player.serverLevel();
        double rate = RadiationGasExposure.getRate(level, player);

        ResourceKey<Biome> biomeKey = level.getBiome(player.blockPosition()).unwrapKey().orElse(null);
        // Zone (behind the walls) or biome, before resistance. Unknown biome (not registered): nothing read here,
        // not even the zone, unlike the accumulated dose
        if (biomeKey != null) rate += BiomeRadiation.getRate(level, player, biomeKey);

        // Item radiation cached by RadiationCapability (refreshed when the inventory changes)
        if (config.geigerCountsItems.get()) rate += cap.getRadiation() * config.itemRateFactor.get();

        return RadiationGasExposure.exposurePercent(rate);
    }
}
