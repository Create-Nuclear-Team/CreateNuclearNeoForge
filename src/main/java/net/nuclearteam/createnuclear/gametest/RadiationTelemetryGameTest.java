package net.nuclearteam.createnuclear.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.nuclearteam.createnuclear.CNEntityType;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetryModule;
import net.nuclearteam.createnuclear.foundation.telemetry.TelemetrySession;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Telemetry test batch: each test opens a {@code radiation} telemetry session named after its scenario
 * ({@code scenario=} on {@code session started}), sets the scenario up, lets it run, then closes the session. The
 * sessions are written to {@code run/debug/createnuclear/telemetry} and read by {@code ./gradlew telemetryReport}.
 * Launched by {@code ./gradlew runGameTestTelemetry} only.
 * <p>
 * The tests check the set-up only (the session started, the level of the dose given), never the gameplay: the report
 * reads the result. Rules shared by every test:
 * <ul>
 *   <li>templates in the namespace {@value #NAMESPACE}: {@code runGameTestServer} ({@code createnuclear}) never runs
 *       them;</li>
 *   <li>one batch per test: batches run one after the other, so one session per scenario, with nothing else recorded
 *       at the same time;</li>
 *   <li>mobs without AI, so they stay where they were placed, and one Radiation level per test;</li>
 *   <li>carriers are mutants ({@code irradiated_cow}): they accumulate the dose and emit, but never get the effect,
 *       so they do not die. A pig at Radiation IV (10 health, hits of 8) dies within 10 ticks, after one or two
 *       emissions;</li>
 *   <li>the session is stopped before {@code succeed()}, then the test removes its own entities: the framework
 *       discards the entities left at the end of a test, which would close their episodes as {@code discarded};</li>
 *   <li>the session is {@value #SESSION_MARGIN_SECONDS} s longer than the test, so it stops by itself if the test
 *       never ends, and the next batch can still start its own.</li>
 * </ul>
 */
@GameTestHolder(RadiationTelemetryGameTest.NAMESPACE)
@PrefixGameTestTemplate(false)
public class RadiationTelemetryGameTest {
    /** Namespace of the telemetry batch; {@code runGameTestTelemetry} enables only this one. */
    static final String NAMESPACE = CreateNuclear.MOD_ID + "_telemetry";
    /** Copy of {@code createnuclear:empty_platform} (5 × 3 × 5) in {@value #NAMESPACE}. */
    private static final String STRUCTURE = "empty_platform";

    /** The session outlives the test by this much: safety stop if the test never ends. */
    private static final int SESSION_MARGIN_SECONDS = 10;
    /** The test times out this long after its planned end. */
    private static final int TIMEOUT_MARGIN_TICKS = 100;

    private static final int DEATHS_TICKS = 600;
    private static final int CHAIN_TICKS = 1200;
    private static final int BLOCKING_TICKS = 400;
    private static final int DISCARD_TICKS = 100;

    /** Mutants of the contagion chain: under {@code detail_limit_mobs} (10), so every one is tracked. */
    private static final int CHAIN_LENGTH = 8;
    private static final int CHAIN_SPACING = 2;

    /** Carrier, one block of material, target at 3 blocks: the ray between the centres only crosses the wall block. */
    private static final BlockPos CARRIER_POS = new BlockPos(0, 2, 2);
    private static final BlockPos WALL_POS = new BlockPos(1, 2, 2);
    private static final BlockPos TARGET_POS = new BlockPos(3, 2, 2);

    /** A running scenario: its session, the entities and blocks to remove once it is stopped. */
    private static final class Scenario {
        private final GameTestHelper helper;
        private final TelemetrySession session;
        private final List<Entity> entities = new ArrayList<>();
        private final List<Runnable> cleanups = new ArrayList<>();

        private Scenario(GameTestHelper helper, TelemetrySession session) {
            this.helper = helper;
            this.session = session;
        }

        /** Spawns a mob at {@code pos} of the test structure, without AI, removed at the end. */
        <T extends Mob> T mob(EntityType<T> type, BlockPos pos) {
            T mob = helper.spawn(type, pos);
            mob.setNoAi(true);
            entities.add(mob);
            return mob;
        }

        /** Spawns a mutant ({@code irradiated_cow}): carries and passes on the dose without ever getting the effect. */
        Mob mutant(BlockPos pos) {
            return mob(CNEntityType.IRRADIATED_COW.get(), pos);
        }

        /** Spawns a survival player, ticked by the test every tick while it is in the level, removed at the end. */
        ServerPlayer player(BlockPos pos) {
            ServerPlayer player = RadiationSurvivalPlayerGameTest.spawnSurvivalPlayer(helper, pos);
            entities.add(player);
            helper.onEachTick(() -> {
                if (!player.isRemoved()) player.doTick();
            });
            return player;
        }

        /** Registers an action run once the session is stopped, e.g. removing a block. */
        void onClose(Runnable cleanup) {
            cleanups.add(cleanup);
        }

        /**
         * Stops the session, then removes the entities and runs the clean-ups: once the session is stopped, their
         * removal is not recorded. Calling it again does nothing more.
         */
        void close() {
            session.stop(TelemetrySession.StopReason.COMMAND);
            for (Entity entity : entities) {
                if (entity instanceof ServerPlayer player) RadiationSurvivalPlayerGameTest.remove(player);
                else if (!entity.isRemoved()) entity.discard();
            }
            entities.clear();
            cleanups.forEach(Runnable::run);
            cleanups.clear();
        }

        /** Runs an action; on failure the scenario is closed before the failure is reported. */
        void guarded(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException e) {
                close();
                throw e;
            }
        }

        /** Closes the scenario {@code ticks} ticks after the start of the test, then the test succeeds. */
        void endAfter(int ticks) {
            helper.runAfterDelay(ticks, () -> {
                close();
                helper.succeed();
            });
        }
    }

    /**
     * Starts the session of a scenario.
     *
     * @param scenario name written as {@code scenario=} on {@code session started}
     * @param ticks    planned length of the test
     * @throws GameTestAssertException if the session did not start (e.g. one is already running)
     */
    private static Scenario start(GameTestHelper helper, String scenario, int ticks) {
        TelemetrySession.StartResult result = TelemetrySession.start(helper.getLevel().getServer(),
                ticks / 20 + SESSION_MARGIN_SECONDS, RadiationTelemetryModule.ID, false, null, scenario);
        if (!result.started())
            throw new GameTestAssertException("session " + scenario + " did not start: " + result.error());
        return new Scenario(helper, result.session());
    }

    /**
     * Dose that holds an entity at Radiation {@code level} during a test: just under the next threshold, or
     * {@code max_dose} for IV. With the default settings, the decay after {@code decay_delay} does not take it down
     * a level within 600 ticks.
     *
     * @param level 1 (Radiation I) to 4 (Radiation IV)
     */
    private static double doseFor(int level) {
        CRadiation config = CNConfigs.server().radiation;
        return switch (level) {
            case 1 -> config.radiationLevel1.get() - 1;
            case 2 -> config.radiationLevel2.get() - 1;
            case 3 -> config.radiationLevel3.get() - 1;
            default -> config.maxDose.get();
        };
    }

    /** Fails if {@link #doseFor} does not give {@code level} with the current settings. */
    private static void checkLevel(GameTestHelper helper, int level) {
        double dose = doseFor(level);
        helper.assertTrue(EntityRadiationSource.level(dose) == level,
                "dose " + dose + " should give Radiation level " + level + ", gives " + EntityRadiationSource.level(dose));
    }

    // ---- Scenario 4: deaths by mob type and level -------------------------------------------------

    /**
     * A bat, a villager, a zombie and a survival player, at the four corners of the platform. All get the same dose
     * packet after {@link RadiationSurvivalPlayerGameTest#WAIT_TICKS} ticks (past the player's spawn invulnerability),
     * then the scenario runs until {@value #DEATHS_TICKS} ticks. The player keeps full hunger, so it regenerates.
     */
    private static void deaths(GameTestHelper helper, int level) {
        Scenario s = start(helper, "deaths_level_" + level, DEATHS_TICKS);
        s.guarded(() -> {
            checkLevel(helper, level);
            Mob zombie = s.mob(EntityType.ZOMBIE, new BlockPos(0, 2, 4));
            // Against the sun only: the radiation damage ignores armor
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            List<LivingEntity> targets = List.of(
                    s.mob(EntityType.BAT, new BlockPos(0, 2, 0)),
                    s.mob(EntityType.VILLAGER, new BlockPos(4, 2, 0)),
                    zombie,
                    s.player(new BlockPos(4, 2, 4)));

            double dose = doseFor(level);
            helper.runAfterDelay(RadiationSurvivalPlayerGameTest.WAIT_TICKS, () -> s.guarded(() -> {
                for (LivingEntity target : targets) RadiationCapability.addDosePacket(target, dose);
            }));
            s.endAfter(DEATHS_TICKS);
        });
    }

    @GameTest(template = STRUCTURE, timeoutTicks = DEATHS_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_deaths_level_1")
    public void deathsLevel1(GameTestHelper helper) {
        deaths(helper, 1);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = DEATHS_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_deaths_level_2")
    public void deathsLevel2(GameTestHelper helper) {
        deaths(helper, 2);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = DEATHS_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_deaths_level_3")
    public void deathsLevel3(GameTestHelper helper) {
        deaths(helper, 3);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = DEATHS_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_deaths_level_4")
    public void deathsLevel4(GameTestHelper helper) {
        deaths(helper, 4);
    }

    // ---- Scenario 5: contagion chain without a source ---------------------------------------------

    /**
     * {@value #CHAIN_LENGTH} mutants in a line, {@value #CHAIN_SPACING} blocks apart, the first at Radiation IV, no
     * other source. Mutants never die of it, so no death cuts the chain. The line goes past the platform: the mutants
     * have no gravity.
     */
    @GameTest(template = STRUCTURE, timeoutTicks = CHAIN_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_contagion_chain")
    public void contagionChain(GameTestHelper helper) {
        Scenario s = start(helper, "contagion_chain", CHAIN_TICKS);
        s.guarded(() -> {
            checkLevel(helper, 4);
            List<Mob> chain = new ArrayList<>();
            for (int i = 0; i < CHAIN_LENGTH; i++) {
                Mob mutant = s.mutant(new BlockPos(i * CHAIN_SPACING, 2, 2));
                // Past the platform: nothing to stand on
                mutant.setNoGravity(true);
                chain.add(mutant);
            }
            RadiationCapability.addDosePacket(chain.getFirst(), doseFor(4));
            s.endAfter(CHAIN_TICKS);
        });
    }

    // ---- Scenario 6: one block of material between a carrier and a target -------------------------

    /**
     * A mutant carrier at Radiation IV, one block of {@code block} (none if {@code null}), a mutant target at 3 blocks:
     * neither dies, so the rate behind the wall is recorded for the whole test. Only the entity source is tested: no
     * gas. Water is placed still: its first flow tick is cancelled, and nothing next to it changes, so no other one
     * is scheduled. The block is removed once the session is stopped.
     */
    private static void blocking(GameTestHelper helper, String material, @Nullable Block block) {
        Scenario s = start(helper, "blocking_" + material, BLOCKING_TICKS);
        s.guarded(() -> {
            checkLevel(helper, 4);
            if (block != null) {
                helper.setBlock(WALL_POS, block);
                // Water would flow onto the platform, up to the carrier and the target
                helper.getLevel().getFluidTicks().clearArea(new BoundingBox(helper.absolutePos(WALL_POS)));
                s.onClose(() -> helper.setBlock(WALL_POS, Blocks.AIR));
                helper.assertBlockPresent(block, WALL_POS);
            }
            Mob carrier = s.mutant(CARRIER_POS);
            s.mutant(TARGET_POS);
            RadiationCapability.addDosePacket(carrier, doseFor(4));
            s.endAfter(BLOCKING_TICKS);
        });
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_none")
    public void blockingNone(GameTestHelper helper) {
        blocking(helper, "none", null);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_glass")
    public void blockingGlass(GameTestHelper helper) {
        blocking(helper, "glass", Blocks.GLASS);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_water")
    public void blockingWater(GameTestHelper helper) {
        blocking(helper, "water", Blocks.WATER);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_planks")
    public void blockingPlanks(GameTestHelper helper) {
        blocking(helper, "planks", Blocks.OAK_PLANKS);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_logs")
    public void blockingLogs(GameTestHelper helper) {
        blocking(helper, "logs", Blocks.OAK_LOG);
    }

    @GameTest(template = STRUCTURE, timeoutTicks = BLOCKING_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_blocking_stone")
    public void blockingStone(GameTestHelper helper) {
        blocking(helper, "stone", Blocks.STONE);
    }

    // ---- Scenario 8: episode closed by discard() ---------------------------------------------------

    /**
     * A mutant carrier at Radiation IV and a pig target at 2 blocks; the target is discarded halfway, during the
     * session, so its episode ends with the reason {@code discarded}.
     */
    @GameTest(template = STRUCTURE, timeoutTicks = DISCARD_TICKS + TIMEOUT_MARGIN_TICKS, batch = "telemetry_episode_discarded")
    public void episodeEndsWhenDiscarded(GameTestHelper helper) {
        Scenario s = start(helper, "episode_discarded", DISCARD_TICKS);
        s.guarded(() -> {
            checkLevel(helper, 4);
            Mob carrier = s.mutant(CARRIER_POS);
            Mob target = s.mob(EntityType.PIG, new BlockPos(2, 2, 2));
            RadiationCapability.addDosePacket(carrier, doseFor(4));
            // Halfway: the carrier has emitted several times, the target is irradiated
            helper.runAfterDelay(DISCARD_TICKS / 2, target::discard);
            s.endAfter(DISCARD_TICKS);
        });
    }
}
