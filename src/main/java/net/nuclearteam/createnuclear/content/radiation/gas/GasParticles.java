package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.nuclearteam.createnuclear.content.radiation.telemetry.GasTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;

import java.util.List;

/**
 * Invisible mode of the gas (task 6, step 3): green dust particles sent by the server to the players near the
 * cloud, so the gas, which is not a block, can be seen. Default mode; the visible mode (fake blocks) comes later.
 * <p>
 * The cells are grouped in cubes of {@code 2^GROUP_SHIFT} blocks (step 3b). Each group sends <b>one packet per
 * second</b> to every player within 32 blocks (distance checked by {@code ServerLevel.sendParticles}), with all the
 * particles of that second ({@code count}). The tick of each group within the second comes from a hash of its
 * position, so the groups are spread over the 20 ticks and the cloud as a whole stays continuous.
 * <p>
 * Number of particles of a group = sum of the chances of its cells (chance per second of the former gas block,
 * {@code RadiationGasBlock.animateTick}: 1 in 2 at 15, 1 in 16 at 1), the fractional part drawn at random: same
 * average density as one particle per cell. They are spread around the centre of the group weighted by these
 * chances, with a gaussian spread of {@link #SPREAD}.
 * <p>
 * Step 3a (one packet per particle) was measured too heavy: about 37 KB/s per nearby player for one source of
 * strength 15. Network traffic still grows with the size of the cloud and the number of nearby players; it is
 * measured by the telemetry ({@link GasTelemetry#onParticles}). If it is still too heavy, the plan is to sync the
 * nearby concentrations and spawn the particles on the client instead.
 */
public final class GasParticles {
    private GasParticles() {}

    /** Dev switch: {@code false} = no particle at all. */
    static final boolean ENABLED = true;
    /**
     * Dev setting: size of a group, as a power of 2. 2 = cubes of 4×4×4 cells (traffic divided by about 3 to 4
     * compared with one packet per particle), 3 = cubes of 8×8×8 (about 15 to 20, blurrier cloud).
     * Measured on 27/12/2026: one source of strength 15 gives about 160 packets/s at 2 and 26 packets/s at 3; 3 is
     * kept, the look of the cloud is still to be judged.
     */
    static final int GROUP_SHIFT = 3;

    /**
     * Standard deviation of the gaussian spread of the particles around the centre of their group, in blocks, on
     * each axis: a quarter of the size of the group (1 block for 4×4×4, 2 blocks for 8×8×8).
     */
    private static final double SPREAD = (1 << GROUP_SHIFT) / 4.0;

    /**
     * Estimated size of one particle packet ({@code ClientboundLevelParticlesPacket} with a dust particle), in bytes,
     * for the telemetry: packet id and length (~2), long-distance flag (1), position (3 doubles, 24), spread
     * (3 floats, 12), speed (4), count (4), particle type (~1), dust colour (3 floats, 12) and scale (4). Not
     * compressed (below the compression threshold). An estimate: the real bytes are not read.
     */
    public static final int PACKET_BYTES = 64;
    private static final int TICKS_PER_SECOND = 20;

    /**
     * Called every tick by {@code RadiationGasManager.onLevelTick}, with the map of the last gas update.
     * Nothing to do without player in the level: no random draw, no telemetry.
     *
     * @param concentrations concentration map of the dimension, read only
     */
    static void tick(ServerLevel level, Long2DoubleOpenHashMap concentrations) {
        if (!ENABLED || concentrations.isEmpty()) return;
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;

        // Tick of the second: only the groups whose hash falls on it send their packet now
        int slot = (int) (level.getGameTime() % TICKS_PER_SECOND);
        // Group key -> {sum of the chances, sums of x, y and z weighted by the chances}
        Long2ObjectOpenHashMap<double[]> groups = new Long2ObjectOpenHashMap<>();
        concentrations.long2DoubleEntrySet().fastForEach(e -> {
            int c = RadiationGasBlock.displayLevel(e.getDoubleValue());
            if (c < 1 ) return;

            long key = e.getLongKey();
            int x = BlockPos.getX(key);
            int y = BlockPos.getY(key);
            int z = BlockPos.getZ(key);
            long group = BlockPos.asLong(x >> GROUP_SHIFT, y >> GROUP_SHIFT, z >> GROUP_SHIFT);
            if (Math.floorMod(HashCommon.mix(group), TICKS_PER_SECOND) != slot) return;

            // Chance per second of the former block: 1 in 2 at 15, 1 in 16 at 1
            double chance = 1.0 / (RadiationGasBlock.MAX_CONCENTRATION + 2 - c);
            double[] sums = groups.get(group);
            if (sums == null) {
                sums = new  double[4];
                groups.put(group, sums);
            }
            sums[0] += chance;
            sums[1] += chance * (x + 0.5);
            sums[2] += chance * (y + 0.5);
            sums[3] += chance * (z + 0.5);
        });

        RandomSource random = level.getRandom();
        int packets = 0;
        for (double[] sums : groups.values()) {
            // Whole part of the expected number, plus one with the probability of the fractional part
            int count = (int) sums[0];
            if (random.nextDouble() < sums[0] - count) count++;
            if (count == 0) continue;

            // Centre of the group weighted by the chances. false = normal distance (32 blocks): returns false when
            // the player is too far, so only the packets actually sent are counted
            double x = sums[1] / sums[0];
            double y = sums[2] / sums[0];
            double z = sums[3] / sums[0];
            for (ServerPlayer player : players) {
                // Visible mode: the fake blocks already show their own particles (RadiationGasBlock.animateTick)
                if (GasFakeBlocks.isVisible(player)) continue;
                if (level.sendParticles(player, RadiationGasBlock.DEBUG_PARTICLE, false, x, y, z, count, SPREAD, SPREAD, SPREAD, 0)) {
                    packets++;
                }
            }
        }

        if (RadiationTelemetry.isRecording()) GasTelemetry.onParticles(level, packets);
    }
}
