package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;

/**
 * Nuage de gaz radioactif émis par une source.
 * <p>
 * Le gaz se propage dans l'air par un parcours en largeur (BFS) à partir de la source,
 * jusqu'à une portée qui dépend de la force. La concentration de chaque bloc ne dépend
 * que de sa distance à la source : plus on est proche, plus elle est élevée.
 * <p>
 * La concentration est décimale et sans plafond (le mode "sum" peut dépasser 15) ;
 * elle n'est ramenée à 1..15 que pour l'affichage ({@link RadiationGasBlock#displayLevel}).
 */
public class RadiationCloud {
    private static final double RANGE_PER_STRENGTH = 1.0; // portée en blocs par point de force : force 15 => 15 blocs
    private static final int EXPANSION_PER_UPDATE = 1;    // vitesse de fuite : blocs de distance gagnés à chaque update (20 ticks)
    private static final int MAX_CELLS = 16384;           // garde-fou : nombre max de blocs visités par le BFS
    private static final double FALLOFF = 0.06;           // atténuation par bloc de distance

    private final BlockPos origin;
    private int strength;  // 0 = n'émet pas ; pas de plafond (un réacteur pourra dépasser 15)
    private int reach;     // distance actuellement atteinte par le gaz, avance jusqu'à getRange()

    public RadiationCloud(BlockPos origin) {
        this.origin = origin;
    }

    public BlockPos getOrigin() { return origin; }
    public int getStrength() { return strength; }

    public void setStrength(int strength) {
        this.strength = Math.max(0, strength);
    }

    /** Distance maximale (en pas de BFS) que le gaz peut atteindre avec la force actuelle. */
    public int getRange() {
        return (int) Math.ceil(strength * RANGE_PER_STRENGTH);
    }

    /**
     * Fait avancer le nuage d'une étape et recalcule sa concentration.
     *
     * @return position (long) -> concentration décimale, sans plafond
     */
    public Long2DoubleOpenHashMap update(ServerLevel level) {
        Long2DoubleOpenHashMap result = new Long2DoubleOpenHashMap();
        int range = getRange();
        if (range <= 0) {
            // Source éteinte : on repart de zéro, elle refuira progressivement si elle se rallume
            reach = 0;
            return result;
        }

        // Expansion progressive : le gaz gagne EXPANSION_PER_UPDATE blocs par update, sans dépasser la portée
        // (si la force baisse, reach est ramené tout de suite à la nouvelle portée)
        reach = Math.min(reach + EXPANSION_PER_UPDATE, range);

        // BFS : du plus proche au plus loin => la zone autour de la source est remplie en priorité.
        // distances : position (long) -> nombre de pas depuis la source (6 directions => distance de Manhattan,
        // le nuage a donc une forme de losange à l'air libre ; à revoir avec la courbe, étape 6).
        Long2IntOpenHashMap distances = new Long2IntOpenHashMap();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        // Points de départ : les 6 voisins de la source, à distance 1
        for (Direction dir : Direction.values())
            visit(level, origin.relative(dir), 1, distances, queue);

        int farthest = 0; // plus grande distance réellement atteinte (murs compris)
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            int d = distances.get(pos.asLong());
            farthest = d; // en BFS, les distances sortent de la file dans l'ordre croissant
            // On garde le bloc mais on ne s'étend pas au-delà de reach (ni au-delà du garde-fou)
            if (d >= reach || distances.size() >= MAX_CELLS) continue;
            for (Direction dir : Direction.values()) {
                visit(level, pos.relative(dir), d + 1, distances, queue);
            }
        }

        // Bloqué par des murs avant reach = zone fermée. On cale reach dessus :
        // si un mur casse plus tard, la fuite repart progressivement au lieu d'apparaître d'un coup.
        if (farthest < reach) reach = farthest;

        // Concentration de chaque bloc atteint, selon sa distance à la source
        distances.long2IntEntrySet().fastForEach(e -> {
            double c = concentrationAt(e.getIntValue(), range);
            if (c > 0) result.put(e.getLongKey(), c);
        });
        return result;
    }

    /**
     * Concentration à une distance donnée de la source.
     * <ul>
     *   <li>{@code 1 / (1 + FALLOFF × d)} : décroissance avec la distance ;</li>
     *   <li>{@code edgeFade} : ramène la concentration presque à zéro au bord de la portée,
     *       pour éviter une coupure nette (force 15 : ~7,9 -> 0 sans lui, ~0,5 au bord avec).</li>
     * </ul>
     * Exemple force 15 : d=1 -> 13,3 ; d=5 -> 7,9 ; d=10 -> 3,5 ; d=15 -> 0,5.
     */
    private double concentrationAt(int distance, int range) {
        double edgeFade = 1.0 - (double) distance / (range + 1); // 1 à la source, 1/(range+1) au bord
        return strength * edgeFade / (1.0 + FALLOFF * distance);
    }

    /**
     * Ajoute un bloc au BFS s'il laisse passer le gaz et n'a pas encore été visité.
     *
     * @param d distance (en pas) entre ce bloc et la source
     */
    private static void visit(ServerLevel level, BlockPos pos, int d, Long2IntOpenHashMap distances, ArrayDeque<BlockPos> queue) {
        long key = pos.asLong();
        if (distances.containsKey(key)) return;
        if (!level.isLoaded(pos)) return;                 // gère aussi la hauteur du monde
        BlockState state = level.getBlockState(pos);
        // WIP : tout bloc autre que l'air ou le gaz lui-même = 100% de résistance
        if (!state.isAir() && !(state.getBlock() instanceof RadiationGasBlock)) return;
        distances.put(key, d);
        queue.add(pos);
    }
}
