package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.nuclearteam.createnuclear.content.radiation.gas.GasOverlapMode;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasBlock;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasManager;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.Locale;

/**
 * Debug : affiche la concentration de gaz radioactif sur un bloc (valeur décimale réelle,
 * niveau d'affichage 0..15 et mode de combinaison actif).
 * <p>
 * Utile car le gaz est invisible et n'existe pas sous forme de bloc : F3 ne peut pas le lire.
 * <ul>
 *   <li>{@code /cn radiationGas} : bloc aux pieds de celui qui exécute la commande ;</li>
 *   <li>{@code /cn radiationGas <x y z>} : bloc donné (doit être chargé).</li>
 * </ul>
 * Texte en dur (pas de clé de traduction) : commande de debug, à ranger plus tard sous
 * {@code /cn radiation ...} avec {@code visible on|off} (tâche 6).
 */
public class RadiationGasCommand {
    private static final String POS = "pos";

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("radiationGas")
                .requires(cs -> cs.hasPermission(2)) // admin uniquement
                // Sans argument : position de la source de la commande (le joueur), arrondie au bloc
                .executes(ctx -> run(ctx, BlockPos.containing(ctx.getSource().getPosition())))
                .then(Commands.argument(POS, BlockPosArgument.blockPos()).executes(ctx -> run(ctx, BlockPosArgument.getLoadedBlockPos(ctx, POS))));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, BlockPos pos) {
        ServerLevel level = ctx.getSource().getLevel();
        double c = RadiationGasManager.get(level).getConcentration(pos);
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();

        // Locale.ROOT : point décimal quelle que soit la langue du système (sinon "17,10")
        String text = String.format(Locale.ROOT, "Gas at %d %d %d: %.2f (display %d, mode %s)",
                pos.getX(), pos.getY(), pos.getZ(), c, RadiationGasBlock.displayLevel(c), mode);
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);

        return Command.SINGLE_SUCCESS;
    }
}
