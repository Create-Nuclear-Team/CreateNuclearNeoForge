package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/**
 * Exposition d'une entité au gaz radioactif : concentration -> exposition 0..100 % -> dose.
 * <p>
 * La concentration est lue dans la carte de {@link RadiationGasManager} (aucun bloc de gaz posé),
 * au plus fort entre les pieds et les yeux de l'entité.
 * <p>
 * Côté serveur uniquement : le gestionnaire n'existe pas côté client. Le Geiger (tâche 7) passera
 * par la valeur synchronisée avec le joueur, pas par cette classe.
 * <p>
 * Pas encore branché sur l'effet Irradié : l'ajout de la dose dans {@code RadiationCapability}
 * (calcul de {@code totalRaw}) est la tâche 2.
 */
public final class RadiationGasExposure {
    /**
     * Concentration à partir de laquelle l'exposition vaut 100 %.
     * Indépendante du plafond d'affichage ({@link RadiationGasBlock#MAX_CONCENTRATION}) :
     * valeur d'équilibrage, à régler à la tâche 3.
     */
    private static final double SATURATION = 15.0;
    /** Forme de la courbe : plus c'est grand, plus la montée est brutale près de la source. */
    private static final double CURVE = 4.0;
    /**
     * Dose à 100 % d'exposition.
     * À revoir (tâche 2) : supérieure à radiation_level_3 (50), alors que la config décrit ce seuil
     * comme Radiation III et non IV ; le maximum de la config (50) devra aussi être relevé.
     */
    private static final double MAX_DOSE = 60.0;

    private RadiationGasExposure() {}

    /**
     * Exposition de l'entité au gaz. On prend le plus fort entre les pieds et les yeux :
     * une entité dont seule la tête est dans le gaz est exposée.
     *
     * @return 0..100
     */
    public static double getExposurePercent(ServerLevel level, LivingEntity entity) {
        RadiationGasManager manager = RadiationGasManager.get(level);
        double c = Math.max(manager.getConcentration(entity.blockPosition()), manager.getConcentration(BlockPos.containing(entity.getEyePosition())));
        return exposurePercent(c);
    }

    /**
     * Dose de gaz reçue par l'entité.
     *
     * @return 0..{@link #MAX_DOSE}
     */
    public static double getDose(ServerLevel level, LivingEntity entity) {
        return toDose(getExposurePercent(level, entity));
    }

    /**
     * Concentration -> exposition, courbe exponentielle {@code (e^(CURVE·x) - 1) / (e^CURVE - 1)} :
     * vaut 0 pour x = 0, 1 pour x = 1, et la fin de la courbe (proche de la source) grimpe très vite.
     * Au-delà de {@link #SATURATION}, l'exposition reste à 100 % (utile en mode sum, sans plafond).
     * <p>
     * Calcul pur (ni monde ni entité) : utilisé aussi par la commande de debug.
     * Exemples : 13,3 -> ~63 % ; 7,9 -> ~13,5 % ; 3,5 -> ~2,9 % ; 15 et plus -> 100 %.
     *
     * @param concentration concentration décimale, sans plafond
     * @return 0..100
     */
    public static double exposurePercent(double concentration) {
        if (concentration <= 0) return 0;
        double x = Math.min(concentration / SATURATION, 1.0); // 0..1, plafonné à la saturation
        return 100.0 * (Math.exp(CURVE * x) - 1) / (Math.exp(CURVE) - 1);
    }

    /**
     * Exposition -> dose, proportionnelle.
     *
     * @param exposurePercent 0..100
     * @return 0..{@link #MAX_DOSE}
     */
    public static double toDose(double exposurePercent) {
        return exposurePercent / 100.0 * MAX_DOSE;
    }
}
