package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.createmod.catnip.lang.LangBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.foundation.utility.CreateNuclearLang;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Locale;

public class RadiationInfoCommand {
    private static final String ARGUMENT_NAME = "targets";

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("radiationInfo")
            .requires(cs -> cs.hasPermission(2))
            .then(Commands
                .argument(ARGUMENT_NAME, EntityArgument.entities())
                .executes(RadiationInfoCommand::runInfos)
            )
        ;
    }

    private static int runInfos(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        final int COUNT_CARACTERE = 40;
        Collection<? extends Entity> targets = EntityArgument.getEntities(ctx, ARGUMENT_NAME);

        for (Entity target : targets) {
            // getExistingData, not getData: getData would create (and save) an attachment on every targeted
            // entity, paintings and dropped items included.
            RadiationCapability cap = target.getExistingData(CNAttachmentTypes.RADIATION).orElse(null);

            LangBuilder builder = CreateNuclearLang.builder()
                .add(Component.literal("=".repeat(COUNT_CARACTERE)))
                .newLine()
                .add(CreateNuclearLang.translate("command.radiation.info.entity", target.getDisplayName()))
                .newLine();

            if (cap == null) {
                builder.add(CreateNuclearLang.translate("command.radiation.info.no.data")).newLine();
            } else {
                int amp = RadiationCapability.getAmplifier(cap.getDose());
                // %s only: Minecraft translations do not support %d (the raw key would be shown)
                builder
                    .add(CreateNuclearLang.translate("command.radiation.info.dose", format(cap.getDose()),
                        amp < 0 ? "-" : "Radiation " + (amp + 1)))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.decay", format(cap.getDecayDelay() / 20.0)))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.radiation", format(cap.getRadiation())))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.contact", format(cap.getContactRate()), cap.getContactTicks()))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.entity.contagion", format(cap.getEntityRate()),
                        format(cap.getEntityCap())))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.emission",
                        format(EntityRadiationSource.strength(EntityRadiationSource.level(cap.getDose()))),
                        format(EntityRadiationSource.range(EntityRadiationSource.level(cap.getDose())))))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.last.biome", convertResourceLocationToTranslateBiome(cap.getLastBiomeLocation())))
                    .newLine();
            }

            MutableComponent component = builder
                .add(Component.literal("=".repeat(COUNT_CARACTERE)))
                .component();

            ctx.getSource().sendSuccess(() -> component, false);
        }

        return Command.SINGLE_SUCCESS;
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static Component convertResourceLocationToTranslateBiome(@Nullable ResourceLocation biomeLoc) {
        return biomeLoc != null
            ? Component.translatable(String.join(".", "biome", biomeLoc.getNamespace(), biomeLoc.getPath()))
            : CreateNuclearLang.translateDirect("command.radiation.info.last.biome.unknown")
        ;
    }
}
