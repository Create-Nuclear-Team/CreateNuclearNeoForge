package net.nuclearteam.createnuclear.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNBlocks;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationSourceBlock;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Radiation on a survival player created by the test, the way every gametest that needs a player does it.
 * <p>
 * Neither {@code GameTestHelper.makeMockServerPlayerInLevel()} nor NeoForge's {@code FakePlayer} can be used: the
 * first is always creative, so {@code hurt} refuses the radiation damage; the second is invulnerable and never ticks.
 * Four things make a test player usable:
 * <ul>
 *   <li><b>a connection that drops every packet</b>: NeoForge refuses to send a mod payload to a connection that did
 *       not negotiate the network channels, and throws. The radiation attachment is synced to the client, so the first
 *       radiation tick would crash the server. The player is added to the level directly, not through
 *       {@code PlayerList.placeNewPlayer}, so no other mod sends its login packets either;</li>
 *   <li><b>survival game mode</b>: the test level is created in creative, and creative abilities make {@code hurt}
 *       refuse every damage even when {@code isCreative()} is {@code false};</li>
 *   <li><b>{@code doTick()} every tick</b>, called by the test: the server only ticks real network connections, and
 *       {@code doTick()} is what runs {@code LivingEntity.tick()}, so the effects (radiation hits) never run
 *       without it. {@code ServerPlayer.tick()} is still called by the level, so the radiation tick runs anyway;</li>
 *   <li><b>no damage during the first 60 ticks</b>: {@code spawnInvulnerableTime} starts at 60 and {@code hurt}
 *       refuses the radiation type until it reaches 0. Damage is only measured after {@value #WAIT_TICKS} ticks.</li>
 * </ul>
 * The player and the gas source are removed at the end, also when a check fails.
 */
@GameTestHolder(CreateNuclear.MOD_ID)
@PrefixGameTestTemplate(false)
public class RadiationSurvivalPlayerGameTest {
    private static final String STRUCTURE = "empty_platform";
    /** Centre of the 5 × 5 platform. */
    private static final BlockPos SOURCE_POS = new BlockPos(2, 2, 2);
    /** One block from the source. */
    private static final BlockPos PLAYER_POS = new BlockPos(2, 2, 1);
    /**
     * Range of 3 blocks: the cloud goes at most one block past the platform, and the tests of the batch are at least
     * 5 blocks apart, so it never reaches another test. At one block, a rate around 2: Radiation I, the player loses
     * health without dying during the test.
     */
    private static final int SOURCE_STRENGTH = 3;

    /** Wait before measuring the damage: past the 60 ticks of spawn invulnerability, with a margin. */
    public static final int WAIT_TICKS = 100;
    /** The cloud grows one step every 20 ticks: it must reach the player within this time. */
    private static final int GAS_TIMEOUT_TICKS = 200;
    /** Once in the gas, the dose must pass the no-effect threshold within this time. */
    private static final int EFFECT_TIMEOUT_TICKS = 100;
    /** Time over which the damage is measured: a few hits, far from the 20 health points. */
    private static final int MEASURE_TICKS = 40;

    /** Connection of a test player: every packet sent to it is dropped, like NeoForge's {@code FakePlayer}. */
    private static final class DroppingConnection extends ServerGamePacketListenerImpl {
        private DroppingConnection(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
    }

    /**
     * Creates a survival player in the test level, standing at {@code pos} of the test structure. It is in the level
     * (ticked, seen by the radiation code) but not in the server's player list. The caller must call
     * {@code doTick()} on it every tick and {@link #remove} it at the end.
     *
     * @param pos position relative to the test structure
     */
    public static ServerPlayer spawnSurvivalPlayer(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-player");
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Sets player.connection
        new DroppingConnection(level.getServer(), connection, player, CommonListenerCookie.createInitial(profile, false));
        // Explicit: the test level is creative, and creative abilities would refuse every damage
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(pos));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        level.addNewPlayer(player);
        return player;
    }

    /** Removes a player created by {@link #spawnSurvivalPlayer} from its level; does nothing if already removed. */
    public static void remove(ServerPlayer player) {
        if (!player.isRemoved()) player.serverLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
    }

    private static double dose(ServerPlayer player) {
        return player.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
    }

    /** Runs a check; on failure the clean-up runs before the failure is reported. */
    private static void check(Runnable cleanup, Runnable check) {
        try {
            check.run();
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
    }

    /**
     * A survival player next to a gas source of strength {@value #SOURCE_STRENGTH}, both placed at tick 0: the cloud
     * grows while the player's spawn invulnerability runs out. Once {@value #WAIT_TICKS} ticks have passed, the gas
     * has reached the player and the Radiation effect is there, health must go down over {@value #MEASURE_TICKS}
     * ticks. Fails if the gas never reaches the player ({@value #GAS_TIMEOUT_TICKS} ticks) or the effect never shows
     * ({@value #EFFECT_TIMEOUT_TICKS} ticks in the gas).
     * <p>
     * Hunger is set below the natural regeneration level and saturation to 0, so regeneration cannot hide the
     * damage.
     */
    @GameTest(template = STRUCTURE, timeoutTicks = GAS_TIMEOUT_TICKS + EFFECT_TIMEOUT_TICKS + MEASURE_TICKS + 60)
    public void survivalPlayerTakesRadiationDamageInGas(GameTestHelper helper) {
        helper.setBlock(SOURCE_POS, CNBlocks.RADIATION_SOURCE.get().defaultBlockState()
                .setValue(RadiationSourceBlock.STRENGTH, SOURCE_STRENGTH));
        ServerPlayer player = spawnSurvivalPlayer(helper, PLAYER_POS);
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().setSaturation(0);
        Runnable cleanup = () -> {
            remove(player);
            helper.setBlock(SOURCE_POS, Blocks.AIR);
        };

        // Tick at which the gas reached the player, then tick at which the measure started, -1 until then
        long[] gasTick = {-1};
        long[] measureStart = {-1};
        float[] healthAtStart = {-1};

        helper.onEachTick(() -> {
            if (player.isRemoved()) return;
            player.doTick();
            check(cleanup, () -> {
                long now = helper.getTick();
                if (gasTick[0] < 0) {
                    if (RadiationGasExposure.getRate(helper.getLevel(), player) > 0) gasTick[0] = now;
                    else helper.assertTrue(now < GAS_TIMEOUT_TICKS,
                            "the gas cloud did not reach the player within " + GAS_TIMEOUT_TICKS + " ticks");
                    return;
                }
                if (measureStart[0] < 0) {
                    if (now >= WAIT_TICKS && player.hasEffect(CNEffects.RADIATION)) {
                        measureStart[0] = now;
                        healthAtStart[0] = player.getHealth();
                    } else {
                        helper.assertTrue(now < Math.max(WAIT_TICKS, gasTick[0] + EFFECT_TIMEOUT_TICKS),
                                "no Radiation effect " + EFFECT_TIMEOUT_TICKS + " ticks after the gas reached the player, dose "
                                        + dose(player));
                    }
                    return;
                }
                if (now < measureStart[0] + MEASURE_TICKS) return;

                float health = player.getHealth();
                helper.assertTrue(health < healthAtStart[0], "health should go down in the gas: " + healthAtStart[0]
                        + " -> " + health + " over " + MEASURE_TICKS + " ticks, dose " + dose(player));
                cleanup.run();
                helper.succeed();
            });
        });
    }
}
