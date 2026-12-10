package net.nuclearteam.createnuclear.content.potato;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.foundation.mixin.client.AgeableListModelAccessor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Renders the {@link StuckRodEntity rods} planted in a living entity, anchored to a cube of its model so
 * they follow its animations (like vanilla arrows stuck in players, but at the actual impact point).
 * <p>
 * The first time a rod is rendered, the flight ray is cast against the posed cubes of the model: the hit
 * cube and the hit point/direction in its part space are stored in {@link StuckRodEntity#anchor}. Every
 * frame, the cube's current pose brings them back to the world.
 * <p>
 * Supported models: {@link HierarchicalModel}, {@link AgeableListModel} and {@link ListModel}, i.e. most
 * vanilla mobs. Others (GeckoLib...) are marked unsupported and {@link StuckRodRenderer} places the rod on
 * the hitbox instead.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class StuckRodLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

    /** The ray starts a bit before the hitbox entry point and goes through the whole body. */
    private static final double RAY_BACK = 0.5;
    private static final double RAY_FORWARD = 4.0;
    /** Max gap between the model origin and the entity position for the render to be the world one. */
    private static final double WORLD_RENDER_TOLERANCE = 0.5;

    public StuckRodLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (EntityType<?> type : event.getEntityTypes())
            addTo(event.getRenderer(type));
        for (PlayerSkin.Model skin : event.getSkins())
            addTo(event.getSkin(skin));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addTo(@Nullable EntityRenderer<?> renderer) {
        if (renderer instanceof LivingEntityRenderer living)
            living.addLayer(new StuckRodLayer(living));
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, T entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        List<StuckRodEntity> rods = StuckRodEntity.getClientRods(entity);
        if (rods.isEmpty())
            return;

        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (!isWorldRender(poseStack, entity, partialTick, camera))
            return;

        List<PosedCube> cubes = collectCubes(getParentModel(), poseStack);
        if (cubes == null) {
            for (StuckRodEntity rod : rods)
                rod.anchor.state = StuckRodEntity.ModelAnchor.State.UNSUPPORTED;
            return;
        }

        for (StuckRodEntity rod : rods) {
            StuckRodEntity.ModelAnchor anchor = rod.anchor;
            if (anchor.state == StuckRodEntity.ModelAnchor.State.UNKNOWN)
                resolve(rod, entity, cubes, partialTick, camera);
            if (anchor.state == StuckRodEntity.ModelAnchor.State.RESOLVED)
                renderAnchored(rod, cubes, bufferSource, packedLight);
        }
    }

    /**
     * Entities are also rendered in GUIs (inventory, horse screen), where the pose stack is not camera
     * relative: rods are drawn in world space, so skip those. In the world, the model origin, once the
     * {@code translate(0, -1.501, 0)} of {@link LivingEntityRenderer} is undone, is the entity position.
     */
    private static boolean isWorldRender(PoseStack poseStack, LivingEntity entity, float partialTick, Vec3 camera) {
        Vector3f origin = poseStack.last().pose().transformPosition(new Vector3f(0, 1.501f, 0));
        Vec3 expected = entity.getPosition(partialTick).subtract(camera);
        return expected.distanceToSqr(origin.x, origin.y, origin.z) < WORLD_RENDER_TOLERANCE * WORLD_RENDER_TOLERANCE;
    }

    // ---------------------------------------------------------------------------------------------
    // Model cubes
    // ---------------------------------------------------------------------------------------------

    /**
     * @param key  identifies the cube across frames: root part, path in it, cube index
     * @param pose cube part space -> camera relative world
     */
    private record PosedCube(String key, Matrix4f pose, AABB box) {}

    /** @return the posed visible cubes, or {@code null} if the model type is not supported */
    @Nullable
    private static List<PosedCube> collectCubes(EntityModel<?> model, PoseStack poseStack) {
        List<PosedCube> cubes = new ArrayList<>();
        if (model instanceof HierarchicalModel<?> hierarchical) {
            visit(hierarchical.root(), "r", poseStack, cubes);
        } else if (model instanceof AgeableListModel<?> ageable) {
            // Same transforms as AgeableListModel#renderToBuffer.
            AgeableListModelAccessor accessor = (AgeableListModelAccessor) ageable;
            poseStack.pushPose();
            if (ageable.young) {
                if (accessor.createnuclear$scaleHead()) {
                    float scale = 1.5f / accessor.createnuclear$babyHeadScale();
                    poseStack.scale(scale, scale, scale);
                }
                poseStack.translate(0.0f, accessor.createnuclear$babyYHeadOffset() / 16.0f,
                    accessor.createnuclear$babyZHeadOffset() / 16.0f);
            }
            visitAll(accessor.createnuclear$headParts(), "h", poseStack, cubes);
            poseStack.popPose();
            poseStack.pushPose();
            if (ageable.young) {
                float scale = 1.0f / accessor.createnuclear$babyBodyScale();
                poseStack.scale(scale, scale, scale);
                poseStack.translate(0.0f, accessor.createnuclear$bodyYOffset() / 16.0f, 0.0f);
            }
            visitAll(accessor.createnuclear$bodyParts(), "b", poseStack, cubes);
            poseStack.popPose();
        } else if (model instanceof ListModel<?> list) {
            visitAll(list.parts(), "l", poseStack, cubes);
        } else {
            return null;
        }
        return cubes.isEmpty() ? null : cubes;
    }

    private static void visitAll(Iterable<ModelPart> parts, String prefix, PoseStack poseStack, List<PosedCube> cubes) {
        int i = 0;
        for (ModelPart part : parts)
            visit(part, prefix + i++, poseStack, cubes);
    }

    private static void visit(ModelPart root, String rootKey, PoseStack poseStack, List<PosedCube> cubes) {
        if (!root.visible)
            return;
        root.visit(poseStack, (pose, path, index, cube) -> {
            if (!isDrawn(root, path))
                return;
            // Cube coordinates are in pixels; ModelPart#compile divides them by 16.
            AABB box = new AABB(cube.minX / 16.0, cube.minY / 16.0, cube.minZ / 16.0,
                cube.maxX / 16.0, cube.maxY / 16.0, cube.maxZ / 16.0);
            cubes.add(new PosedCube(rootKey + path + "#" + index, new Matrix4f(pose.pose()), box));
        });
    }

    /** {@link ModelPart#visit} ignores visibility: check the part at {@code path} and its parents. */
    private static boolean isDrawn(ModelPart root, String path) {
        ModelPart part = root;
        if (!path.isEmpty()) {
            for (String name : path.substring(1).split("/")) {
                if (!part.visible || !part.hasChild(name))
                    return false;
                part = part.getChild(name);
            }
        }
        return part.visible && !part.skipDraw;
    }

    // ---------------------------------------------------------------------------------------------
    // Anchoring
    // ---------------------------------------------------------------------------------------------

    /**
     * Casts the flight ray against the cubes and anchors the rod to the nearest hit. If the ray misses the
     * model (hitbox larger than the model), the cube closest to the ray is used.
     */
    private static void resolve(StuckRodEntity rod, LivingEntity target, List<PosedCube> cubes, float partialTick, Vec3 camera) {
        Vec3 direction = rod.getDirection(partialTick).normalize();
        Vec3 entry = StuckRodEntity.entryPoint(rod.getAttachedPosition(target, partialTick), direction).subtract(camera);
        Vec3 start = entry.subtract(direction.scale(RAY_BACK));
        Vec3 end = entry.add(direction.scale(RAY_FORWARD));

        PosedCube best = null;
        Vec3 bestLocal = null;
        double bestDist = Double.MAX_VALUE;
        for (PosedCube cube : cubes) {
            Matrix4f inverse = new Matrix4f(cube.pose()).invert();
            Optional<Vec3> hit = cube.box().clip(transform(inverse, start), transform(inverse, end));
            if (hit.isEmpty())
                continue;
            double dist = transform(cube.pose(), hit.get()).distanceToSqr(start);
            if (dist < bestDist) {
                best = cube;
                bestLocal = hit.get();
                bestDist = dist;
            }
        }

        if (best == null) {
            for (PosedCube cube : cubes) {
                Vec3 center = transform(cube.pose(), cube.box().getCenter());
                Vec3 onRay = closestOnSegment(start, end, center);
                double dist = onRay.distanceToSqr(center);
                if (dist < bestDist) {
                    best = cube;
                    Vec3 local = transform(new Matrix4f(cube.pose()).invert(), onRay);
                    bestLocal = clampInto(cube.box(), local);
                    bestDist = dist;
                }
            }
        }

        if (best == null) {
            rod.anchor.state = StuckRodEntity.ModelAnchor.State.UNSUPPORTED;
            return;
        }
        Matrix4f inverse = new Matrix4f(best.pose()).invert();
        rod.anchor.cubeKey = best.key();
        rod.anchor.point.set((float) bestLocal.x, (float) bestLocal.y, (float) bestLocal.z);
        inverse.transformDirection(direction.toVector3f(), rod.anchor.direction);
        rod.anchor.state = StuckRodEntity.ModelAnchor.State.RESOLVED;
    }

    private static void renderAnchored(StuckRodEntity rod, List<PosedCube> cubes, MultiBufferSource bufferSource, int packedLight) {
        ItemStack item = rod.getItem();
        if (item.isEmpty())
            return;
        PosedCube cube = null;
        for (PosedCube candidate : cubes) {
            if (candidate.key().equals(rod.anchor.cubeKey)) {
                cube = candidate;
                break;
            }
        }
        // Part hidden this frame (or model changed): draw nothing rather than a floating rod.
        if (cube == null)
            return;

        Vector3f point = cube.pose().transformPosition(rod.anchor.point, new Vector3f());
        Vector3f dir = cube.pose().transformDirection(rod.anchor.direction, new Vector3f());
        if (dir.lengthSquared() < 1.0E-8f)
            return;
        Vec3 direction = new Vec3(dir.normalize());
        Vec3 center = StuckRodEntity.rodCenter(new Vec3(point), direction);

        // The entity pose stack starts camera relative and unrotated (LevelRenderer), like a fresh one.
        PoseStack world = new PoseStack();
        world.translate(center.x, center.y, center.z);
        StuckRodRenderer.renderRod(world, bufferSource, packedLight, item, direction, rod.getId(), rod.level());
    }

    // ---------------------------------------------------------------------------------------------
    // Math helpers
    // ---------------------------------------------------------------------------------------------

    private static Vec3 transform(Matrix4f matrix, Vec3 pos) {
        return new Vec3(matrix.transformPosition((float) pos.x, (float) pos.y, (float) pos.z, new Vector3f()));
    }

    private static Vec3 closestOnSegment(Vec3 start, Vec3 end, Vec3 point) {
        Vec3 segment = end.subtract(start);
        double t = point.subtract(start).dot(segment) / segment.lengthSqr();
        return start.add(segment.scale(Math.max(0.0, Math.min(1.0, t))));
    }

    private static Vec3 clampInto(AABB box, Vec3 pos) {
        return new Vec3(
            Math.max(box.minX, Math.min(box.maxX, pos.x)),
            Math.max(box.minY, Math.min(box.maxY, pos.y)),
            Math.max(box.minZ, Math.min(box.maxZ, pos.z)));
    }
}
