package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.telemetry.GasTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;

import java.util.*;

/**
 * Invisible mode of the gas (task 6, step 3): green dust particles sent by the server to the players near the
 * cloud, so the gas, which is not a block, can be seen. Default mode; the players in visible mode
 * ({@link GasFakeBlocks}) receive no particle from here.
 * <p>
 * The cells are grouped in cubes of {@code 2^shift} blocks (step 3b). The size is chosen by each player in the client
 * config ({@code gas_particle_group}, step 6), sent by {@link GasParticleGroupPacket} and clamped between
 * {@link #MIN_GROUP_SHIFT} and {@link #MAX_GROUP_SHIFT}; {@link #DEFAULT_GROUP_SHIFT} until the client has sent it.
 * The groups are computed once per size in use, so usually once or twice per tick.
 * <p>
 * Each group sends <b>one packet per second</b> to every player within 32 blocks (distance checked by
 * {@code ServerLevel.sendParticles}), with all the particles of that second ({@code count}). The tick of each group
 * within the second comes from a hash of its position, so the groups are spread over the 20 ticks and the cloud as a
 * whole stays continuous.
 * <p>
 * Number of particles of a group = sum of the chances of its cells (chance per second of the former gas block,
 * {@code RadiationGasBlock.animateTick}: 1 in 2 at 15, 1 in 16 at 1), the fractional part drawn at random: same
 * average density as one particle per cell. They are spread around the centre of the group weighted by these
 * chances, with a gaussian spread of a quarter of the size of the group.
 * <p>
 * Step 3a (one packet per particle) was measured too heavy: about 37 KB/s per nearby player for one source of
 * strength 15. Network traffic still grows with the size of the cloud and the number of nearby players; it is
 * measured by the telemetry ({@link GasTelemetry#onParticles}). If it is still too heavy, the plan is to sync the
 * nearby concentrations and spawn the particles on the client instead.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class GasParticles {
    private GasParticles() {}

    /** Dev switch: {@code false} = no particle at all. */
    static final boolean ENABLED = true;

    /**
     * Smallest group size, as a power of 2: cubes of 4×4×4 cells. Below that the traffic comes back close to one
     * packet per particle (step 3a), so the server refuses it even from a modified client.
     */
    public static final int MIN_GROUP_SHIFT = 2;
    /** Largest group size, as a power of 2: cubes of 16×16×16 cells, the lightest and blurriest cloud. */
    public static final int MAX_GROUP_SHIFT = 4;
    /**
     * Group size of the client config by default, and on the server until the client has sent its own: cubes of
     * 8×8×8 cells. Measured on 27/12/2026 with one source of strength 15: about 160 packets/s per nearby player
     * at 2 (4×4×4) and 26 packets/s at 3, against about 590 with one packet per particle.
     */
    public static final int DEFAULT_GROUP_SHIFT = 3;

    /**
     * Group size chosen by each player, by UUID, already clamped. Written by {@link #setGroupShift} (packet handled on
     * the main server thread), removed on logout, cleared when the server stops.
     */
    private static final Map<UUID, Integer> GROUP_SHIFTS = new HashMap<>();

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

        // Players who receive particles, by group size
        Int2ObjectArrayMap<List<ServerPlayer>> byShift = new Int2ObjectArrayMap<>();
        for (ServerPlayer player : players) {
            // Visible mode: the fake blocks already show their own particles (RadiationGasBlock.animateTick)
            if (GasFakeBlocks.isVisible(player)) continue;
            int shift = GROUP_SHIFTS.getOrDefault(player.getUUID(), DEFAULT_GROUP_SHIFT);
            List<ServerPlayer> list = byShift.get(shift);
            if (list == null) {
                list = new ArrayList<>();
                byShift.put(shift, list);
            }
            list.add(player);
        }

        // Tick of the second: only the groups whose hash falls on it send their packet now
        int slot = (int) (level.getGameTime() % TICKS_PER_SECOND);
        int packets = 0;
        for (Int2ObjectMap.Entry<List<ServerPlayer>> entry : byShift.int2ObjectEntrySet()) {
            packets += send(level, concentrations, slot, entry.getIntKey(), entry.getValue());
        }

        if (RadiationTelemetry.isRecording()) GasTelemetry.onParticles(level, packets);
    }

    /**
     * Groups the cells in cubes of {@code 2^shift} blocks and sends the packets of the groups whose tick is
     * {@code slot} to the given players.
     *
     * @return number of packets actually sent (players within 32 blocks)
     */
    private static int send(ServerLevel level, Long2DoubleOpenHashMap concentrations, int slot, int shift, List<ServerPlayer> players) {
        // Group key -> {sum of the chances, sums of x, y and z weighted by the chances}
        Long2ObjectOpenHashMap<double[]> groups = new Long2ObjectOpenHashMap<>();
        concentrations.long2DoubleEntrySet().fastForEach(e -> {
            int c = RadiationGasBlock.displayLevel(e.getDoubleValue());
            if (c < 1) return;

            long key = e.getLongKey();
            int x = BlockPos.getX(key);
            int y = BlockPos.getY(key);
            int z = BlockPos.getZ(key);
            long group = BlockPos.asLong(x >> shift, y >> shift, z >> shift);
            if (Math.floorMod(HashCommon.mix(group), TICKS_PER_SECOND) != slot) return;

            // Chance per second of the former block: 1 in 2 at 15, 1 in 16 at 1
            double chance = 1.0 / (RadiationGasBlock.MAX_CONCENTRATION + 2 - c);
            double[] sums = groups.get(group);
            if (sums == null) {
                sums = new double[4];
                groups.put(group, sums);
            }
            sums[0] += chance;
            sums[1] += chance * (x + 0.5);
            sums[2] += chance * (y + 0.5);
            sums[3] += chance * (z + 0.5);
        });

        // Gaussian spread: a quarter of the size of the group (1 block for 4×4×4, 2 for 8×8×8, 4 for 16×16×16)
        double spread = (1 << shift) / 4.0;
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
                if (level.sendParticles(player, RadiationGasBlock.DEBUG_PARTICLE, false, x, y, z, count, spread, spread, spread, 0)) {
                    packets++;
                }
            }
        }
        return packets;
    }

    /**
     * Called by {@link GasParticleGroupPacket#handle}: stores the group size chosen by a player, clamped between
     * {@link #MIN_GROUP_SHIFT} and {@link #MAX_GROUP_SHIFT}. Used from the next tick on.
     */
    static void setGroupShift(ServerPlayer player, int shift) {
        GROUP_SHIFTS.put(player.getUUID(), Math.clamp(shift, MIN_GROUP_SHIFT, MAX_GROUP_SHIFT));
    }

    /** Logout: the choice is forgotten, the client sends it again on its next connection. */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GROUP_SHIFTS.remove(event.getEntity().getUUID());
    }

    /** Server stopped: the static map must not survive into the next world (single player). */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GROUP_SHIFTS.clear();
    }
}
