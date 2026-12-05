package net.nuclearteam.createnuclear.content.radiation.gas;

import java.util.function.DoubleBinaryOperator;

/**
 * Façon de combiner plusieurs sources de gaz qui atteignent le même bloc.
 * Choisie dans la config serveur ({@code radiation.gas_overlap_mode}).
 * <p>
 * La règle est portée par l'enum elle-même : ajouter un mode ne demande pas de toucher
 * au gestionnaire ({@link RadiationGasManager}).
 */
public enum GasOverlapMode {
    /** La source la plus forte l'emporte : pas d'addition. */
    MAX(Math::max),
    /**
     * Les contributions de chaque source s'additionnent, chacune calculée selon sa propre distance.
     * Un point entouré de plusieurs sources reçoit donc plus que la périphérie.
     */
    SUM(Double::sum);

    private final DoubleBinaryOperator combiner;

    GasOverlapMode(DoubleBinaryOperator combiner) {
        this.combiner = combiner;
    }

    /**
     * @param current concentration déjà présente sur le bloc
     * @param added   contribution d'une nouvelle source sur ce bloc
     * @return la concentration combinée
     */
    public double combine(double current, double added) {
        return combiner.applyAsDouble(current, added);
    }
}
