package net.nuclearteam.createnuclear.content.radiation.gas;

import io.netty.buffer.ByteBuf;
import net.createmod.catnip.net.base.ServerboundPacketPayload;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.nuclearteam.createnuclear.CNPackets;

/**
 * Client to server: the size of the gas particle groups chosen in the client config ({@code gas_particle_group}),
 * sent by {@link GasParticlesClient} on connection and whenever the value changes. The server does not trust it:
 * {@link GasParticles#setGroupShift} clamps it.
 *
 * @param groupShift size of a group, as a power of 2 (2 = 4×4×4, 3 = 8×8×8, 4 = 16×16×16)
 */
public record GasParticleGroupPacket(int groupShift) implements ServerboundPacketPayload {
    /** A single var int (one byte for these values). */
    public static final StreamCodec<ByteBuf, GasParticleGroupPacket> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(GasParticleGroupPacket::new, GasParticleGroupPacket::groupShift);

    /** Main server thread (catnip queues the handling). */
    @Override
    public void handle(ServerPlayer player) {
        GasParticles.setGroupShift(player, groupShift);
    }

    @Override
    public PacketTypeProvider getTypeProvider() {
        return CNPackets.GAS_PARTICLE_GROUP;
    }
}
