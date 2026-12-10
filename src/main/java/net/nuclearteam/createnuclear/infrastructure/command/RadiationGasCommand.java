package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.*;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.Locale;

/**
 * Debug: shows the radioactive gas concentration on a block (actual decimal value = rate,
 * display level 0..15 and active overlap mode), with the exposure and dose it would give.
 * If the command is run by a living entity, also shows its actual rate
 * (max of feet / eyes, see {@link RadiationGasExposure#getRate}).
 * <p>
 * Useful because the gas is invisible and does not exist as a block: F3 cannot read it.
 * <ul>
 *   <li>{@code /cn radiationGas}: block at the feet of whoever runs the command;</li>
 *   <li>{@code /cn radiationGas <x y z>}: given block (must be loaded);</li>
 *   <li>{@code /cn radiationGas profile <strength>}: theoretical profile of a source, distance by distance
 *       (proximity of the sigmoid curve, rate, exposure, dose and Radiation level).</li>
 * </ul>
 * Hard-coded text (no translation key): debug command, to be moved later under
 * {@code /cn radiation ...} together with {@code visible on|off} (task 6).
 */
public class RadiationGasCommand {
    private static final String POS = "pos";
    private static final String STRENGTH = "strength";

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("radiationGas")
                .requires(cs -> cs.hasPermission(2)) // admins only
                // No argument: position of the command source (the player), rounded to the block
                .executes(ctx -> run(ctx, BlockPos.containing(ctx.getSource().getPosition())))
                // The literal and the "pos" argument are siblings: Brigadier tries the literal first,
                // so "profile" is never parsed as a position. Strength up to 64 to simulate
                // sources stronger than the debug block (reactor leak).
                .then(Commands.literal("profile")
                        .then(Commands.argument(STRENGTH, IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> runProfile(ctx, IntegerArgumentType.getInteger(ctx, STRENGTH)))))
                .then(Commands.argument(POS, BlockPosArgument.blockPos()).executes(ctx -> run(ctx, BlockPosArgument.getLoadedBlockPos(ctx, POS))));
    }

    /**
     * @param pos measured block: rate, exposure and dose at this exact spot
     */
    private static int run(CommandContext<CommandSourceStack> ctx, BlockPos pos) {
        ServerLevel level = ctx.getSource().getLevel();
        double rate = RadiationGasManager.get(level).getConcentration(pos);
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();

        // Locale.ROOT: decimal point whatever the system language (otherwise "17,10")
        // %% = literal "%" character in String.format
        String text = String.format(Locale.ROOT,
                "Gas at %d %d %d: rate %.2f (display %d, mode %s) | exposure %.1f%%, dose %.1f",
                pos.getX(), pos.getY(), pos.getZ(), rate, RadiationGasBlock.displayLevel(rate), mode,
                RadiationGasExposure.exposurePercent(rate), RadiationGasExposure.toDose(rate));
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);

        // Actual rate of whoever runs the command (max of feet / eyes), as the effect uses it.
        // Absent if the command comes from the console or a command block.
        if (ctx.getSource().getEntity() instanceof LivingEntity self) {
            double selfRate = RadiationGasExposure.getRate(level, self);
            String selfText = String.format(Locale.ROOT, "You: rate %.2f, exposure %.1f%%, dose %.1f",
                    selfRate, RadiationGasExposure.exposurePercent(selfRate), RadiationGasExposure.toDose(selfRate));
            ctx.getSource().sendSuccess(() -> Component.literal(selfText), false);
        }

        return Command.SINGLE_SUCCESS;
    }

    /**
     * Theoretical profile of a single source, in open air and in a straight line (along an axis, the
     * effective distance equals the distance in blocks): proximity (sigmoid curve), rate, exposure, dose and
     * Radiation level for each distance, with the same level rule as the effect ({@link RadiationCapability#getAmplifier}).
     * <p>
     * Does not include walls, the entity's resistance, or other sources (items, biome, other gases).
     */
    private static int runProfile(CommandContext<CommandSourceStack> ctx, int strength) {
        int range = RadiationCloud.rangeFor(strength);
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
                "Gas profile: strength %d, range %d (open air, single source)", strength, range));

        // Starts at 1: d = 0 is the source block itself (solid, nobody can stand in it)
        for (int d = 1; d <= range; d++) {
            double proximity = GasTuning.ACTIVE.proximity.at(d, range);
            double rate = RadiationCloud.concentrationAt(strength, d, range);
            double dose = RadiationGasExposure.toDose(rate);
            int amp = RadiationCapability.getAmplifier(dose);
            text.append(String.format(Locale.ROOT, "\nd=%d  prox=%.2f  rate=%.2f  exp=%.1f%%  dose=%.1f  %s",
                    d, proximity, rate, RadiationGasExposure.exposurePercent(rate), dose,
                    amp < 0 ? "none" : "Radiation " + (amp + 1)));
        }

        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return Command.SINGLE_SUCCESS;
    }
}
