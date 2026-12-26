package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.nuclearteam.createnuclear.infrastructure.command.telemetry.TelemetryCommand;

public class CNCommands {
    // Server Commands
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("cn")
            .requires(cs -> cs.hasPermission(0))
            .then(RadiationCommand.register())
            // Old names, kept as aliases: same tree built a second time, not a Brigadier redirect
            // (a redirect does not run the target's "executes" when the command ends on the alias,
            // so "/cn radiationGas" alone would do nothing). To remove once nobody uses them anymore.
            .then(RadiationInfoCommand.register("radiationInfo"))
            .then(RadiationGasCommand.register("radiationGas"))
            .then(TelemetryCommand.register())
        ;
        LiteralCommandNode<CommandSourceStack> createNuclearRoot = dispatcher.register(root);
    }
}
