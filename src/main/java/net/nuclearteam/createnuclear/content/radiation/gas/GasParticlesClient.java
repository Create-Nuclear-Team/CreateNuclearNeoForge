package net.nuclearteam.createnuclear.content.radiation.gas;

import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.nuclearteam.createnuclear.CNPackets;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

/**
 * Client side of the gas particle group size (task 6, step 6): sends the value of the client config
 * ({@code gas_particle_group}) to the server when connecting, and again whenever it changes, so a change made in the
 * config menu applies without reconnecting. The particles themselves are grouped by the server ({@link GasParticles}).
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID, value = Dist.CLIENT)
public final class GasParticlesClient {
    private GasParticlesClient() {}

    /** Last value sent to the server, -1 = nothing sent on this connection yet. */
    private static int sent = -1;

    /**
     * Every client tick: compares the config with the last value sent (a cheap read). Nothing is sent before the
     * play phase ({@code getConnection} is {@code null}), nor to a server without the mod ({@code hasChannel}).
     */
    @SubscribeEvent
    public static void  onClientTick(ClientTickEvent.Post event) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(CNPackets.GAS_PARTICLE_GROUP.getType())) return;

        int shift = CNConfigs.client().gasParticleGroup.get();
        if (shift == sent) return;
        CatnipServices.NETWORK.sendToServer(new GasParticleGroupPacket(shift));
        sent = shift;
    }

    /** Disconnection: the next server knows nothing yet, the value is sent again on the next connection. */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        sent = -1;
    }
}
