package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.nuclearteam.createnuclear.content.radiation.gas.GasFakeBlocks;
import net.nuclearteam.createnuclear.foundation.utility.CreateNuclearLang;

/**
 * Groups the radiation debug commands under {@code /cn radiation ...}:
 * <ul>
 *   <li>{@code /cn radiation gas [pos]} and {@code /cn radiation gas profile <strength>} ({@link RadiationGasCommand});</li>
 *   <li>{@code /cn radiation info <targets>} ({@link RadiationInfoCommand});</li>
 *   <li>{@code /cn radiation visible on|off}: visible mode of the gas (fake blocks) for the player who runs it
 *       only ({@link GasFakeBlocks}).</li>
 * </ul>
 * Admins only.
 * <p>
 * The old names {@code /cn radiationGas} and {@code /cn radiationInfo} stay as aliases, registered in
 * {@link CNCommands}.
 */
public class RadiationCommand {

    /** Builds the {@code radiation} node, to add under {@code /cn}. */
    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("radiation")
            .requires(cs -> cs.hasPermission(2)) // admins only
            .then(RadiationGasCommand.register("gas"))
            .then(RadiationInfoCommand.register("info"))
            .then(Commands.literal("visible")
                    .then(Commands.literal("on").executes(ctx -> setVisible(ctx, true)))
                    .then(Commands.literal("off").executes(ctx -> setVisible(ctx, false)))
            )
        ;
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
