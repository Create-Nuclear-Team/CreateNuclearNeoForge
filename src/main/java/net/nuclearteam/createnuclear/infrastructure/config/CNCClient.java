package net.nuclearteam.createnuclear.infrastructure.config;

import net.createmod.catnip.config.ConfigBase;
import net.nuclearteam.createnuclear.content.radiation.gas.GasParticles;

public class CNCClient extends ConfigBase {
    public final ConfigBool nuclearBombFlash = b(true, "nuclear_bomb_flash", Comments.nuclearBombFlash);
    public final ConfigBool screenShaking   = b(true, "screen_shake",       Comments.screenShaking);
    public final ConfigFloat geigerVolume   = f(1f, 0, 1,  "geiger_volume",     Comments.geigerVolume);
    public final ConfigInt gasParticleGroup = i(GasParticles.DEFAULT_GROUP_SHIFT, GasParticles.MIN_GROUP_SHIFT, GasParticles.MAX_GROUP_SHIFT, "gas_particle_group", Comments.gasParticleGroup);

    @Override
    public String getName() { return "client"; }

    private static class Comments {
        static String nuclearBombFlash = "Enable the bright flash at the start of a nuclear explosion.";
        static String screenShaking = "Enable screen shake effect during a nuclear explosion.";
        static String geigerVolume = "Volume of the Geiger counter clicks (0 to 1), on top of the Players volume slider.";
        static String gasParticleGroup = "Size of the groups of radiation gas particles, as a power of 2: 2 = cubes of 4x4x4 blocks "
                + "(sharper cloud, about 6 times more network traffic), 3 = 8x8x8, 4 = 16x16x16 (lightest, blurriest). "
                + "Sent to the server, which groups the particles it sends you.";
    }
}
