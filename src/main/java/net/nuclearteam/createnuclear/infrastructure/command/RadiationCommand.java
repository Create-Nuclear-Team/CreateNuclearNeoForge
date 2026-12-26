package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.builder.ArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * Groups the radiation debug commands under {@code /cn radiation ...}:
 * <ul>
 *   <li>{@code /cn radiation gas [pos]} and {@code /cn radiation gas profile <strength>} ({@link RadiationGasCommand});</li>
 *   <li>{@code /cn radiation info <targets>} ({@link RadiationInfoCommand}).</li>
 * </ul>
 * Admins only. {@code visible on|off} will be added here (task 6).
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
                .then(RadiationInfoCommand.register("info"));
    }
}
