package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

/**
 * Bloc de gaz radioactif, utilisé uniquement pour le rendu.
 * <p>
 * La concentration réelle vit dans la carte de {@link RadiationGasManager} : ce bloc n'est plus
 * posé dans le monde par le serveur. Il servira aux faux blocs envoyés au seul joueur qui active
 * le mode visible (tâche 6) ; {@link #CONCENTRATION} n'est alors qu'un niveau d'affichage 1..15.
 */
public class RadiationGasBlock extends Block {
    /** Niveau d'affichage maximal (la concentration réelle n'a pas de plafond). */
    public static final int MAX_CONCENTRATION = 15;
    /** Niveau d'affichage du bloc, cf. {@link #displayLevel(double)}. */
    public static final IntegerProperty CONCENTRATION = IntegerProperty.create("concentration", 1, MAX_CONCENTRATION);
    /** WIP : particule verte de debug, partagée avec les particules du gestionnaire (même package). */
    static final DustParticleOptions DEBUG_PARTICLE = new DustParticleOptions(new Vector3f(0.4F, 1F, 0.2F), 1F);

    public RadiationGasBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CONCENTRATION, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CONCENTRATION);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    // Comme le verre : pas de faces internes entre deux blocs de gaz, le nuage se rend comme un seul volume
    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
        return adjacent.is(this) || super.skipRendering(state, adjacent, direction);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /**
     * Nettoyage : le gestionnaire ne pose plus de gaz (la carte en mémoire fait foi), donc tout bloc
     * de gaz côté serveur est un reste du prototype et disparaît.
     * Les faux blocs de la tâche 6 n'existent que côté client : ils ne reçoivent jamais ce tick.
     * Peut être retiré quand plus aucun monde de test ne contient de gaz posé.
     */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /**
     * WIP : particules côté client pour visualiser le bloc, plus denses quand la concentration est haute
     * (1 chance sur 2 à 15, 1 sur 16 à 1). Fonctionnera aussi pour les faux blocs (tâche 6).
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int c = state.getValue(CONCENTRATION);
        if (random.nextInt(MAX_CONCENTRATION + 2 - c) != 0) return;
        level.addParticle(DEBUG_PARTICLE, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
    }

    /**
     * Concentration décimale (sans plafond) -> niveau affiché 0..15.
     * Sert uniquement au rendu (bloc de gaz, plus tard faux blocs et densité des particules) ;
     * 0 = trop faible pour être affiché, aucun bloc.
     */
    public static int displayLevel(double concentration) {
        return Math.clamp((int) Math.round(concentration), 0, MAX_CONCENTRATION);
    }
}
