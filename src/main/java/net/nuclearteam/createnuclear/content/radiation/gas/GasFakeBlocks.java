package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.nuclearteam.createnuclear.CNBlocks;
import net.nuclearteam.createnuclear.CreateNuclear;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Visible mode of the gas (task 6, step 4): <b>fake blocks</b> ({@link RadiationGasBlock}, display level 1..15) sent
 * only to the players who ran {@code /cn radiation gas visible on}. The server world is never modified: the gas stays a
 * map in {@link RadiationGasManager}, and the other players see nothing (only the particles of {@link GasParticles}).
 * <p>
 * After each gas update (every 20 ticks, {@link #afterUpdate}), the blocks a viewer should see are recomputed: gas
 * cells of level 1 or more, within {@link #RANGE} blocks, where the real block is <b>air</b> (a real block is never
 * hidden). Only the difference is sent, one {@link ClientboundBlockUpdatePacket} per block: fake block for a new cell
 * or a changed level, real state for a cell no longer wanted (gas gone, out of range, block placed).
 * <p>
 * The client loses the fake blocks of a chunk when the chunk is sent again or dropped: the chunk is then forgotten
 * ({@link #onChunkSent}, {@link #onChunkUnWatch}) and its fake blocks are sent again on the next update.
 * <p>
 * Not saved: logging out or stopping the server turns the mode off. Nothing to send back at logout: the client drops
 * its world. Server thread only (commands, level tick, events), no synchronisation needed.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class GasFakeBlocks {
    private GasFakeBlocks() {}

    /** Dev setting: distance from the player within which the fake blocks are sent, in blocks (sphere). */
    public static final int RANGE = 48;

    /**
     * Players in visible mode -> fake blocks they received, grouped by chunk (key {@link ChunkPos#toLong()}), each
     * one position (key {@link BlockPos#asLong()}) -> display level sent. Grouped by chunk to forget a whole chunk
     * at once.
     */
    private static final Map<UUID, Long2ObjectOpenHashMap<Long2IntOpenHashMap>> VIEWERS = new HashMap<>();

    /** Used by {@link GasParticles}: a player in visible mode gets no particle from the server. */
    public static boolean isVisible(ServerPlayer player) {
        // isEmpty first: no hash lookup in the usual case (nobody in visible mode)
        return !VIEWERS.isEmpty() && VIEWERS.containsKey(player.getUUID());
    }

    /**
     * Turns the visible mode on for this player. The fake blocks arrive on the next gas update (within a second).
     *
     * @return {@code false} if the mode was already on
     */
    public static boolean enable(ServerPlayer player) {
        return VIEWERS.putIfAbsent(player.getUUID(), new Long2ObjectOpenHashMap<>()) == null;
    }

    /**
     * Turns the visible mode off for this player and sends back the real state of every fake block it received.
     *
     * @return {@code false} if the mode was already off
     */
    public static boolean disable(ServerPlayer player) {
        Long2ObjectOpenHashMap<Long2IntOpenHashMap> sent = VIEWERS.remove(player.getUUID());
        if (sent == null) return false;
        // Level of the player: the blocks of another dimension were already forgotten (onChangedDimension)
        ServerLevel level = player.serverLevel();
        for (Long2IntOpenHashMap chunk : sent.values()) {
            LongIterator it = chunk.keySet().iterator();
            while (it.hasNext()) sendReal(player, level, BlockPos.of(it.nextLong()));
        }

        return true;
    }

    /**
     * Called by {@code RadiationGasManager.onLevelTick} after each gas update, even when the map is empty: the
     * fake blocks of a gas that disappeared are then replaced by the real state.
     *
     * @param concentrations concentration map of the dimension, read only
     */
    static void afterUpdate(ServerLevel level, Long2DoubleOpenHashMap concentrations) {
        if (VIEWERS.isEmpty()) return;
        for (ServerPlayer player : level.players()) {
            Long2ObjectOpenHashMap<Long2IntOpenHashMap> sent = VIEWERS.get(player.getUUID());
            if (sent != null) refresh(player, level, concentrations, sent);
        }
    }

    /**
     * Sends to one viewer the difference between the fake blocks it has ({@code sent}) and those it should see,
     * then updates {@code sent}.
     */
    private static void refresh(ServerPlayer player, ServerLevel level, Long2DoubleOpenHashMap concentrations, Long2ObjectOpenHashMap<Long2IntOpenHashMap> sent) {
        BlockPos center = player.blockPosition();
        // Blocks the player should see: position -> display level. Air only, in a loaded chunk, within range
        Long2IntOpenHashMap wanted = new Long2IntOpenHashMap();
        concentrations.long2DoubleEntrySet().fastForEach(e -> {
            int c = RadiationGasBlock.displayLevel(e.getDoubleValue());
            if (c < 1) return;
            BlockPos pos = BlockPos.of(e.getLongKey());
            if (pos.distSqr(center) > RANGE * RANGE || !level.isLoaded(pos) || !level.getBlockState(pos).isAir()) return;
            wanted.put(e.getLongKey(), c);
        });

        // Blocks sent before and no longer wanted: real state sent back. Explicit iterators to remove while iterating
        ObjectIterator<Long2ObjectMap.Entry<Long2IntOpenHashMap>> chunks = sent.long2ObjectEntrySet().fastIterator();
        while (chunks.hasNext()) {
            Long2IntOpenHashMap chunk = chunks.next().getValue();
            LongIterator it = chunk.keySet().iterator();
            while (it.hasNext()) {
                long key = it.nextLong();
                if (wanted.containsKey(key)) continue;
                sendReal(player, level, BlockPos.of(key));
                it.remove();
            }
            if (chunk.isEmpty()) chunks.remove();
        }

        // New blocks, or display level changed: fake block sent. Same level as already sent: nothing
        wanted.long2IntEntrySet().fastForEach(e -> {
            long key = e.getLongKey();
            int c = e.getIntValue();
            BlockPos pos = BlockPos.of(key);
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            Long2IntOpenHashMap chunk = sent.get(chunkKey);
            if (chunk == null) {
                chunk = new Long2IntOpenHashMap();
                sent.put(chunkKey, chunk);
            }
            // Default value 0 when absent: never equal to a level of 1..15
            if (chunk.get(key) == c) return;
            chunk.put(key, c);
            player.connection.send(new ClientboundBlockUpdatePacket(pos,
                    CNBlocks.RADIATION_GAS.getDefaultState().setValue(RadiationGasBlock.CONCENTRATION, c)));
        });
    }

    /** Sends the real state of this block to the player only (air, or the block placed since). */
    private static void sendReal(ServerPlayer player, ServerLevel level, BlockPos pos) {
        player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
    }

    /** The client no longer has the fake blocks of this chunk: forgotten, sent again on the next update. */
    private static void forget(ServerPlayer player, ChunkPos chunk) {
        if (VIEWERS.isEmpty()) return;
        Long2ObjectOpenHashMap<Long2IntOpenHashMap> sent = VIEWERS.get(player.getUUID());
        if (sent != null) sent.remove(chunk.toLong());
    }

    /** Chunk sent (again) to the player, after the packet: its real data replaced the fake blocks on the client. */
    @SubscribeEvent
    public static void onChunkSent(ChunkWatchEvent.Sent event) {
        forget(event.getPlayer(), event.getPos());
    }

    /** Chunk dropped by the client (out of view distance): its fake blocks are gone with it. */
    @SubscribeEvent
    public static void onChunkUnWatch(ChunkWatchEvent.UnWatch event) {
        forget(event.getPlayer(), event.getPos());
    }

    /** Change of dimension: the client dropped the old world, the mode stays on in the new one. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Long2ObjectOpenHashMap<Long2IntOpenHashMap> sent = VIEWERS.get(event.getEntity().getUUID());
        if (sent != null) sent.clear();
    }

    /** Logout: mode turned off, nothing to send back (the client drops its world). */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        VIEWERS.remove(event.getEntity().getUUID());
    }

    /** Server stopped: in single player, the static map would otherwise survive into the next world. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        VIEWERS.clear();
    }
}
