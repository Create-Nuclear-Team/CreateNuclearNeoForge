package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.*;
import net.nuclearteam.createnuclear.foundation.utility.CreateNuclearLang;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

import java.util.Locale;

/**
 * Debug: shows the radioactive gas concentration on a block (actual decimal value = rate,
 * display level 0..15 and active overlap mode), with the exposure and the dose gained per second.
 * If the command is run by a living entity, also shows its actual gas rate
 * (max of feet / eyes, see {@link RadiationGasExposure#getRate}) and its accumulated dose.
 * <p>
 * Useful because the gas is invisible and does not exist as a block: F3 cannot read it.
 * <ul>
 *   <li>{@code /cn radiation gas}: block at the feet of whoever runs the command;</li>
 *   <li>{@code /cn radiation gas <x y z>}: given block (must be loaded);</li>
 *   <li>{@code /cn radiation gas profile <strength>}: theoretical profile of a source, distance by distance
 *       (proximity of the sigmoid curve, rate, exposure, gain per second, time to reach each Radiation level);</li>
 *   <li>{@code /cn radiation gas visible on|off}: visible mode of the gas (fake blocks) for the player who runs it
 *       only ({@link GasFakeBlocks}).</li>
 * </ul>
 * Also reachable under the old name {@code /cn radiationGas} (alias, see {@link CNCommands}), {@code visible}
 * included.
 * <p>
 * Hard-coded text (no translation key) for the debug readings; {@code visible} uses translation keys.
 */
public class RadiationGasCommand {
    private static final String POS = "pos";
    private static final String STRENGTH = "strength";

    /**
     * @param literal name of the command node: {@code "gas"} under {@code /cn radiation} ({@link RadiationCommand}),
     *                or {@code "radiationGas"} for the old alias
     */
    public static ArgumentBuilder<CommandSourceStack, ?> register(String literal) {
        return Commands.literal(literal)
                .requires(cs -> cs.hasPermission(2)) // admins only
                // No argument: position of the command source (the player), rounded to the block
                .executes(ctx -> run(ctx, BlockPos.containing(ctx.getSource().getPosition())))
                // The literals and the "pos" argument are siblings: Brigadier tries the literals first,
                // so "profile" and "visible" are never parsed as a position. Strength up to 64 to simulate
                // sources stronger than the debug block (reactor leak).
                .then(Commands.literal("profile")
                        .then(Commands.argument(STRENGTH, IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> runProfile(ctx, IntegerArgumentType.getInteger(ctx, STRENGTH)))))
                .then(Commands.argument(POS, BlockPosArgument.blockPos()).executes(ctx -> run(ctx, BlockPosArgument.getLoadedBlockPos(ctx, POS))))
                .then(Commands.literal("visible")
                        .then(Commands.literal("on").executes(ctx -> setVisible(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> setVisible(ctx, false)))
                )
                ;
    }

    /**
     * @param pos measured block: rate and exposure at this exact spot
     */
    private static int run(CommandContext<CommandSourceStack> ctx, BlockPos pos) {
        ServerLevel level = ctx.getSource().getLevel();
        double rate = RadiationGasManager.get(level).getConcentration(pos);
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();

        // Locale.ROOT: decimal point whatever the system language (otherwise "17,10")
        // %% = literal "%" character in String.format
        String text = String.format(Locale.ROOT,
                "Gas at %d %d %d: rate %.2f (display %d, mode %s) | exposure %.1f%%, gain %.2f/s",
                pos.getX(), pos.getY(), pos.getZ(), rate, RadiationGasBlock.displayLevel(rate), mode,
                RadiationGasExposure.exposurePercent(rate), gainPerSecond(rate));
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);

        // Actual rate of whoever runs the command (max of feet / eyes), and its accumulated dose (all sources).
        // Absent if the command comes from the console or a command block.
        if (ctx.getSource().getEntity() instanceof LivingEntity self) {
            double selfRate = RadiationGasExposure.getRate(level, self);
            RadiationCapability cap = self.getExistingData(CNAttachmentTypes.RADIATION).orElse(null);
            double dose = cap != null ? cap.getDose() : 0;
            int amp = RadiationCapability.getAmplifier(dose);
            String selfText = String.format(Locale.ROOT,
                    "You: gas rate %.2f, exposure %.1f%% | accumulated dose %.1f (%s), decay in %.1f s, resistance %.2f",
                    selfRate, RadiationGasExposure.exposurePercent(selfRate), dose, levelName(amp),
                    cap != null ? cap.getDecayDelay() / 20.0 : 0, RadiationCapability.getRadiationResistance(self));
            ctx.getSource().sendSuccess(() -> Component.literal(selfText), false);
        }

        return Command.SINGLE_SUCCESS;
    }

    /**
     * Theoretical profile of a single source, in open air and in a straight line (along an axis, the
     * effective distance equals the distance in blocks): proximity (sigmoid curve), rate, exposure, dose gained
     * per second, and the time needed to reach Radiation II, III and IV ({@code radiation_level_1..3}) when staying
     * at that distance from zero, with the same level rule as the effect ({@link RadiationCapability#getAmplifier}).
     * <p>
     * Does not include walls, the entity's resistance, or other sources (items, biome, other gases).
     */
    private static int runProfile(CommandContext<CommandSourceStack> ctx, int strength) {
        CRadiation config = CNConfigs.server().radiation;
        int range = RadiationCloud.rangeFor(strength);
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
                "Gas profile: strength %d, range %d (open air, single source, no resistance). Time to reach II / III / IV:",
                strength, range));

        // Starts at 1: d = 0 is the source block itself (solid, nobody can stand in it)
        for (int d = 1; d <= range; d++) {
            double proximity = GasTuning.ACTIVE.proximity.at(d, range);
            double rate = RadiationCloud.concentrationAt(strength, d, range);
            double gain = gainPerSecond(rate);
            text.append(String.format(Locale.ROOT, "\nd=%d  prox=%.2f  rate=%.2f  exp=%.0f%%  +%.2f/s  %s / %s / %s",
                    d, proximity, rate, RadiationGasExposure.exposurePercent(rate), gain,
                    timeTo(config.radiationLevel1.get(), gain),
                    timeTo(config.radiationLevel2.get(), gain),
                    timeTo(config.radiationLevel3.get(), gain)));
        }

        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Accumulated dose gained per second for a rate, before resistance ({@code gain_speed}). */
    private static double gainPerSecond(double rate) {
        return rate * CNConfigs.server().radiation.gainSpeed.get();
    }

    /** Time to go from 0 to {@code threshold} at {@code gainPerSecond}, e.g. "14s" or "2m05s". */
    private static String timeTo(double threshold, double gainPerSecond) {
        if (gainPerSecond <= 0) return "never";
        long seconds = Math.round(threshold / gainPerSecond);
        return seconds < 60 ? seconds + "s" : String.format(Locale.ROOT, "%dm%02ds", seconds / 60, seconds % 60);
    }

    private static String levelName(int amp) {
        return amp < 0 ? "no effect" : "Radiation " + (amp + 1);
    }

    /**
     * Turns the visible mode on or off for the player who runs the command (not for the others).
     * Message from the keys {@code command.radiation.visible.on|off} (mode changed) and
     * {@code command.radiation.visible.already.on|off} (mode unchanged); only {@code on} takes an argument,
     * the range {@link GasFakeBlocks#RANGE}.
     *
     * @throws CommandSyntaxException if the command does not come from a player (console, command block)
     */
    private static int setVisible(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        boolean changed = on ? GasFakeBlocks.enable(player) : GasFakeBlocks.disable(player);
        String key = "command.radiation.visible." + (changed ? "" : "already.") + (on ? "on" : "off");
        Component text = on && changed
                ? CreateNuclearLang.translateDirect(key, GasFakeBlocks.RANGE)
                : CreateNuclearLang.translateDirect(key);
        ctx.getSource().sendSuccess(() -> text, false);
        return Command.SINGLE_SUCCESS;
    }
}
