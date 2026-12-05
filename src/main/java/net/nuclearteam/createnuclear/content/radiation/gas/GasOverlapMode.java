package net.nuclearteam.createnuclear.content.radiation.gas;

import java.util.function.DoubleBinaryOperator;

/**
 * How several gas sources reaching the same block are combined.
 * Chosen in the server config ({@code radiation.gas_overlap_mode}).
 * <p>
 * The rule is carried by the enum itself: adding a mode does not require touching
 * the manager ({@link RadiationGasManager}).
 */
public enum GasOverlapMode {
    /** The strongest source wins: no addition. */
    MAX(Math::max),
    /**
     * The contributions of every source are added, each computed from its own distance.
     * A point surrounded by several sources therefore receives more than the outskirts.
     */
    SUM(Double::sum);

    private final DoubleBinaryOperator combiner;

    GasOverlapMode(DoubleBinaryOperator combiner) {
        this.combiner = combiner;
    }

    /**
     * @param current concentration already present on the block
     * @param added   contribution of a new source on this block
     * @return the combined concentration
     */
    public double combine(double current, double added) {
        return combiner.applyAsDouble(current, added);
    }
}
