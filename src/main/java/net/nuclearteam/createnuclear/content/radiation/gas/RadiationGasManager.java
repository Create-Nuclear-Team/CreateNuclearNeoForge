package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.HashMap;
import java.util.Map;

/**
 * Gestionnaire du gaz radioactif, un par dimension.
 * <p>
 * Toutes les {@link #UPDATE_INTERVAL} ticks, il fait avancer chaque nuage ({@link RadiationCloud})
 * et combine leurs concentrations dans une carte en mémoire, selon le mode choisi dans la config
 * ({@link GasOverlapMode} : max ou sum).
 * <p>
 * Cette carte fait foi : aucun bloc de gaz n'est posé dans le monde. Le gaz est invisible,
 * l'affichage (particules, faux blocs) est fait à part (tâche 6).
 * <p>
 * WIP : les sources et la carte ne vivent qu'en mémoire. Après un redémarrage, les sources se
 * réinscrivent elles-mêmes (scheduled tick de {@link RadiationSourceBlock}) et les nuages repartent
 * de zéro. La persistance des sources arrive avec le {@code SavedData} (étape 5).
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public class RadiationGasManager {
    /** Intervalle entre deux mises à jour du gaz, en ticks (20 = 1 seconde). */
    private static final int UPDATE_INTERVAL = 20;
    /** WIP : particules envoyées par le serveur pour voir le nuage invisible (remplacées par la tâche 6). */
    private static final boolean DEBUG_PARTICLES = true;
    private static final Map<ResourceKey<Level>, RadiationGasManager> MANAGERS = new HashMap<>();

    /** Nuages actifs, indexés par la position de leur source. */
    private final Map<BlockPos, RadiationCloud> clouds = new HashMap<>();
    /** Source de vérité : position (long) -> concentration décimale, résultat de la dernière mise à jour. */
    private Long2DoubleOpenHashMap concentrations = new Long2DoubleOpenHashMap();

    /** Gestionnaire de la dimension, créé au premier appel. */
    public static RadiationGasManager get(ServerLevel level) {
        return MANAGERS.computeIfAbsent(level.dimension(), k -> new RadiationGasManager());
    }

    /**
     * Déclare une source à cette position, ou met à jour sa force si elle existe déjà.
     * Le nuage garde sa progression (sa portée actuelle) d'un appel à l'autre.
     *
     * @param strength force de la source, 0 = n'émet pas
     */
    public void setSource(BlockPos pos, int strength) {
        clouds.computeIfAbsent(pos.immutable(), RadiationCloud::new).setStrength(strength);
    }

    /** Retire la source ; son gaz disparaît de la carte à la mise à jour suivante. */
    public void removeSource(BlockPos pos) {
        clouds.remove(pos);
    }

    /**
     * Concentration de gaz sur ce bloc, telle que calculée à la dernière mise à jour.
     *
     * @return concentration décimale sans plafond, 0 si le gaz n'atteint pas ce bloc
     */
    public double getConcentration(BlockPos pos) {
        return concentrations.get(pos.asLong()); // valeur par défaut de fastutil : 0
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % UPDATE_INTERVAL == 0)
            get(level).update(level);
    }

    /** Dimension déchargée : on oublie son gestionnaire (rien n'est sauvegardé pour l'instant, cf. étape 5). */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) MANAGERS.remove(level.dimension());
    }

    /** Fait avancer tous les nuages et reconstruit la carte des concentrations. */
    private void update(ServerLevel level) {
        // Aucune source et carte déjà vide : rien à calculer ni à vider
        if (clouds.isEmpty() && concentrations.isEmpty()) return;

        // Plusieurs sources qui se chevauchent : combinées selon la config (max ou sum).
        // Mode lu une seule fois par mise à jour, pas pour chacun des milliers de blocs.
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();
        Long2DoubleOpenHashMap next = new Long2DoubleOpenHashMap();
        for (RadiationCloud cloud : clouds.values())
            // mergeDouble : bloc absent => prend la valeur ; déjà présent => mode.combine(ancienne, nouvelle)
            cloud.update(level).long2DoubleEntrySet().fastForEach(e -> next.mergeDouble(e.getLongKey(), e.getDoubleValue(), mode::combine));
        // On remplace la carte d'un coup : un bloc que plus aucun nuage n'atteint disparaît de lui-même
        concentrations = next;

        if (DEBUG_PARTICLES) spawnDebugParticles(level);
    }

    /**
     * WIP : rend le nuage visible avec des particules envoyées par le serveur ({@code sendParticles},
     * reçu par les joueurs à moins de 32 blocs). Densité qui suit la concentration affichée.
     * Remplacé par la tâche 6 (particules StoC mesurées par la télémétrie, faux blocs).
     */
    private void spawnDebugParticles(ServerLevel level) {
        RandomSource random = level.getRandom();
        concentrations.long2DoubleEntrySet().fastForEach(e -> {
            int c = RadiationGasBlock.displayLevel(e.getDoubleValue());
            // Même densité que RadiationGasBlock.animateTick : 1 chance sur 2 à 15, 1 sur 16 à 1
            if (c < 1 || random.nextInt(RadiationGasBlock.MAX_CONCENTRATION + 2 - c) != 0) return;
            BlockPos pos = BlockPos.of(e.getLongKey());
            // 1 particule au centre du bloc, écart aléatoire de ±0,3 sur chaque axe, vitesse 0
            level.sendParticles(RadiationGasBlock.DEBUG_PARTICLE,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    1, 0.3, 0.3, 0.3, 0);
        });
    }
}
