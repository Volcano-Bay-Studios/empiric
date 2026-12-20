package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.Hitbox;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Workspace;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;
import xyz.volcanobay.empiric.api.part.module.Controls;
import xyz.volcanobay.empiric.api.part.module.Hitboxes;
import xyz.volcanobay.empiric.api.part.module.Shapes;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.PortSpec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/**
 * Aiming at the things in the slots of parts and on the body points of entities.
 */
public final class ThingAim {

    private static final double TOLERANCE = 0.05;
    private static final double STEP = 0.5;
    private static final float SOCKET_HALF = 1;
    private static final double ENTITY_REACH = 3;

    private record Candidate(ThingTarget target, UUID top, boolean open) {
    }

    private record Node(Thing thing, Matrix4f toBlock, boolean open) {
    }

    private interface Visitor {

        void visitBlockThing(Thing thing, BlockPos pos, Vec3 start, Vec3 end);

        void visitPiece(Piece piece, BlockPos pos, Vec3 start, Vec3 end);

        void visitEntity(Entity entity, EntityThingRoot root, BlockPos block, Vec3 start, Vec3 end);
    }

    private interface TargetFinder<T> {

        void find(Thing thing, Matrix4f toBlock, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity, List<T> targets);
    }

    private ThingAim() {
    }

    /**
     * Whether a hit of vanilla's own aim hides a target that was found along the same ray. A hit on the target's own
     * entity or block thing never hides it.
     *
     * @param hit The hit of the vanilla aim, which may be null
     * @param from The start of the ray, in world coordinates
     * @param targetBlock The block of the target
     * @param targetEntity The entity the target is on, or null if it is on a block
     * @param targetDistance The distance of the target along the ray, in blocks
     * @param partsPass Whether a hit on a part in the grid never hides a target on a block
     */
    public static boolean hides(Level level, @Nullable HitResult hit, Vec3 from, BlockPos targetBlock, @Nullable Entity targetEntity, double targetDistance, boolean partsPass) {
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            return false;
        }
        boolean same = hit instanceof EntityHitResult entityHit && entityHit.getEntity() == targetEntity
                || targetEntity == null && hit instanceof BlockHitResult blockHit && (partsPass && Parts.isPart(level, blockHit) || BlockThings.root(level, targetBlock) != null && blockHit.getBlockPos().equals(targetBlock));
        return !same && isBehind(hit, from, targetDistance);
    }

    /**
     * @return Whether the hit is nearer to {@code from} than the distance, give or take a small margin
     */
    public static boolean isBehind(HitResult hit, Vec3 from, double distance) {
        return hit.getLocation().distanceTo(from) + TOLERANCE < distance;
    }

    /**
     * Finds what a ray aims at among the things in the slots of the parts it passes. A thing in a slot is aimed at
     * through its own boxes, and an empty slot through its room. They win over the body of the part they are in when
     * they are in front of it or flush with it, and the bodies of other parts block them. A bay or surface is open, so
     * what is in it can be aimed at through the body around it. Things on the body points of entities, and empty
     * points, are aimed at through their boxes too, and the bodies of parts block them.
     *
     * @param from In world coordinates
     * @return The nearest target, or null if there is none or the nearest thing is the body of a part, which
     * {@link xyz.volcanobay.empiric.api.part.Selection} handles
     */
    public static @Nullable ThingTarget pick(Level level, Vec3 from, Vec3 to) {
        Map<UUID, Double> bodies = new HashMap<>();
        List<Candidate> candidates = new ArrayList<>();
        walk(level, from, to, new Visitor() {
            @Override
            public void visitBlockThing(Thing thing, BlockPos pos, Vec3 start, Vec3 end) {
                collect(thing, thing.root().toBlockMatrix(thing), thing.id(), pos, start, end, null, candidates);
            }

            @Override
            public void visitPiece(Piece piece, BlockPos pos, Vec3 start, Vec3 end) {
                double body = Double.MAX_VALUE;
                for (OrientedBox box : piece.hitBoxes()) {
                    body = Math.min(body, distance(box, start, end));
                }
                bodies.put(piece.id, body);
                if (!piece.thing.children().isEmpty() || ThingSlots.any(piece.type)) {
                    collect(piece.thing, piece.toBlockMatrix(), piece.id, pos, start, end, null, candidates);
                }
            }

            @Override
            public void visitEntity(Entity entity, EntityThingRoot root, BlockPos block, Vec3 start, Vec3 end) {
                collectEntity(entity, root, block, start, end, candidates);
            }
        });
        candidates.sort(Comparator.comparingDouble(candidate -> candidate.target().distance()));
        for (Candidate candidate : candidates) {
            double limit = Double.MAX_VALUE;
            for (Map.Entry<UUID, Double> body : bodies.entrySet()) {
                if (candidate.open() && body.getKey().equals(candidate.top())) {
                    continue;
                }
                limit = Math.min(limit, body.getValue());
            }
            if (candidate.target().distance() <= limit + TOLERANCE) {
                return candidate.target();
            }
        }
        return null;
    }

    /**
     * Finds the nearest port a ray aims at, on the things in the slots of parts and on the things on entities near the
     * ray, including everything inside them. Each port is aimed at through a small cube around its frame. The bodies of
     * things never block a port.
     *
     * @param from In world coordinates
     * @return The nearest port, or null if the ray hits none
     */
    public static @Nullable PortTarget pickPort(Level level, Vec3 from, Vec3 to) {
        return nearest(level, from, to, ThingAim::findPorts, PortTarget::distance);
    }

    private static void findPorts(Thing thing, Matrix4f toBlock, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity, List<PortTarget> targets) {
        for (PortSpec port : ThingPorts.all(thing.type())) {
            float half = port.size / 2;
            OrientedBox box = new OrientedBox(new AABB(-half, -half, -half, half, half, half), new Matrix4f(toBlock).mul(ThingPorts.frame(port)));
            Vec3 hit = box.clip(start, end).orElse(null);
            if (hit != null) {
                targets.add(new PortTarget(thing, port, box, hit.distanceTo(start) / 16, block, hit, entity));
            }
        }
    }

    /**
     * Finds the nearest control a ray aims at, on the things in the slots of parts and on the things on entities near
     * the ray, including everything inside them. Each control is aimed at through its box. The bodies of things never
     * block a control.
     *
     * @param from In world coordinates
     * @return The nearest control, or null if the ray hits none
     */
    public static @Nullable ControlTarget pickControl(Level level, Vec3 from, Vec3 to) {
        return nearest(level, from, to, ThingAim::findControls, ControlTarget::distance);
    }

    private static void findControls(Thing thing, Matrix4f toBlock, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity, List<ControlTarget> targets) {
        for (ControlSpec control : ThingControls.all(thing.type())) {
            Matrix4f frame = new Matrix4f(toBlock).mul(Controls.frame(control));
            OrientedBox box = new OrientedBox(Controls.box(control), frame);
            Vec3 hit = box.clip(start, end).orElse(null);
            if (hit != null) {
                Vector3f local = new Matrix4f(frame).invert().transformPosition(new Vector3f((float) hit.x, (float) hit.y, (float) hit.z));
                targets.add(new ControlTarget(thing, control, box, hit.distanceTo(start) / 16, block, hit, new Vector2f(local.x, local.y), entity));
            }
        }
    }

    private static Set<BlockPos> blocksAlong(Vec3 from, Vec3 to) {
        int steps = Math.max(1, (int) Math.ceil(from.distanceTo(to) / STEP));
        Set<BlockPos> positions = new LinkedHashSet<>();
        for (int i = 0; i <= steps; i++) {
            positions.add(BlockPos.containing(from.lerp(to, i / (double) steps)));
        }
        return positions;
    }

    private static void walk(Level level, Vec3 from, Vec3 to, Visitor visitor) {
        OctLevel oct = OctLevel.get(level);
        Set<UUID> seen = new HashSet<>();
        for (BlockPos pos : blocksAlong(from, to)) {
            Thing blockThing = BlockThings.find(level, pos);
            boolean newBlockThing = blockThing != null && seen.add(blockThing.id());
            boolean parts = Parts.hasParts(level, pos);
            if (!newBlockThing && !parts) {
                continue;
            }
            Vec3 origin = Vec3.atLowerCornerOf(pos);
            Vec3 start = from.subtract(origin).scale(16);
            Vec3 end = to.subtract(origin).scale(16);
            if (newBlockThing) {
                visitor.visitBlockThing(blockThing, pos, start, end);
            }
            if (!parts) {
                continue;
            }
            for (Piece piece : Workspace.cached(oct, pos).pieces()) {
                if (seen.add(piece.id)) {
                    visitor.visitPiece(piece, pos, start, end);
                }
            }
        }
        AABB area = new AABB(from, to).inflate(ENTITY_REACH);
        for (Entity entity : level.getEntities((Entity) null, area, ThingAim::holdsOrHasPoints)) {
            EntityThingRoot root = EntityThings.of(entity);
            BlockPos block = root.anchor();
            Vec3 origin = Vec3.atLowerCornerOf(block);
            Vec3 start = from.subtract(origin).scale(16);
            Vec3 end = to.subtract(origin).scale(16);
            visitor.visitEntity(entity, root, block, start, end);
        }
    }

    private static <T> @Nullable T nearest(Level level, Vec3 from, Vec3 to, TargetFinder<T> finder, ToDoubleFunction<T> distance) {
        List<T> targets = new ArrayList<>();
        walk(level, from, to, new Visitor() {
            @Override
            public void visitBlockThing(Thing thing, BlockPos pos, Vec3 start, Vec3 end) {
                collectTree(thing, thing.root().toBlockMatrix(thing), pos, start, end, null);
            }

            @Override
            public void visitPiece(Piece piece, BlockPos pos, Vec3 start, Vec3 end) {
                collectTree(piece.thing, piece.toBlockMatrix(), pos, start, end, null);
            }

            @Override
            public void visitEntity(Entity entity, EntityThingRoot root, BlockPos block, Vec3 start, Vec3 end) {
                for (Thing top : root.all().values()) {
                    collectTree(top, root.toBlockMatrix(top), block, start, end, entity);
                }
            }

            private void collectTree(Thing top, Matrix4f topToBlock, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity) {
                Deque<Node> nodes = new ArrayDeque<>();
                nodes.push(new Node(top, topToBlock, false));
                while (!nodes.isEmpty()) {
                    Node node = nodes.pop();
                    for (Thing child : node.thing().children()) {
                        nodes.push(new Node(child, new Matrix4f(node.toBlock()).mul(child.toParent()), false));
                    }
                    finder.find(node.thing(), node.toBlock(), block, start, end, entity, targets);
                }
            }
        });
        T nearest = null;
        for (T target : targets) {
            if (nearest == null || distance.applyAsDouble(target) < distance.applyAsDouble(nearest)) {
                nearest = target;
            }
        }
        return nearest;
    }

    private static void collectEntity(Entity entity, EntityThingRoot root, BlockPos block, Vec3 start, Vec3 end, List<Candidate> candidates) {
        Vec3 position = entity.position().subtract(Vec3.atLowerCornerOf(block)).scale(16);
        for (Map.Entry<String, Thing> entry : root.all().entrySet()) {
            Thing top = entry.getValue();
            SlotSpec heldAt = BodyPoints.get(entity, entry.getKey());
            if (heldAt != null && heldAt.hidden) {
                continue;
            }
            Matrix4f toBlock = root.toBlockMatrix(top);
            ThingTarget target = bodyTarget(null, top, entry.getKey(), toBlock, block, start, end, entity);
            if (target != null) {
                candidates.add(new Candidate(target, entity.getUUID(), false));
            }
            collect(top, toBlock, entity.getUUID(), block, start, end, entity, candidates);
        }
        for (SlotSpec point : BodyPoints.all(entity).values()) {
            if (point.hidden || root.get(point.id) != null) {
                continue;
            }
            Matrix4f frame = new Matrix4f().translation((float) position.x, (float) position.y, (float) position.z).mul(BodyPoints.frame(entity, point, 1));
            OrientedBox box = new OrientedBox(slotBox(point), frame);
            Vec3 hit = box.clip(start, end).orElse(null);
            if (hit != null) {
                ThingTarget target = new ThingTarget(null, null, point.id, box, hit.distanceTo(start) / 16, block, hit, entity);
                candidates.add(new Candidate(target, entity.getUUID(), false));
            }
        }
    }

    private static boolean holdsOrHasPoints(Entity entity) {
        EntityThingRoot root = EntityThings.find(entity);
        return root != null && !root.isEmpty() || BodyPoints.hasAny(entity);
    }

    private static void collect(Thing top, Matrix4f topToBlock, UUID topId, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity, List<Candidate> candidates) {
        Deque<Node> nodes = new ArrayDeque<>();
        nodes.push(new Node(top, topToBlock, false));
        while (!nodes.isEmpty()) {
            Node node = nodes.pop();
            Set<String> filled = new HashSet<>();
            for (Thing child : node.thing().children()) {
                Matrix4f toBlock = new Matrix4f(node.toBlock()).mul(child.toParent());
                SlotSpec spec = child.slotSpec();
                if (spec != null && spec.hidden || ThingSlots.buried(child)) {
                    continue;
                }
                boolean open = node.open() || spec != null && spec.kind != SlotKind.SOCKET;
                ThingTarget target = bodyTarget(node.thing(), child, child.slot(), toBlock, block, start, end, entity);
                if (target != null) {
                    candidates.add(new Candidate(target, topId, open));
                    if (child.slot() != null) {
                        filled.add(child.slot());
                    }
                }
                nodes.push(new Node(child, toBlock, open));
            }
            for (SlotSpec spec : ThingSlots.all(node.thing().type())) {
                if (spec.hidden) {
                    continue;
                }
                if (spec.capacity > 0 && node.thing().children(spec.id).size() >= spec.capacity) {
                    continue;
                }
                if (spec.kind != SlotKind.SOCKET && filled.contains(spec.id)) {
                    continue;
                }
                Matrix4f frame = new Matrix4f(node.toBlock()).mul(Thing.slotFrame(spec, Pose.IDENTITY));
                OrientedBox box = new OrientedBox(slotBox(spec), frame);
                Vec3 hit = box.clip(start, end).orElse(null);
                if (hit != null) {
                    ThingTarget target = new ThingTarget(node.thing(), null, spec.id, box, hit.distanceTo(start) / 16, block, hit, entity);
                    candidates.add(new Candidate(target, topId, node.open() || spec.kind != SlotKind.SOCKET));
                }
            }
        }
    }

    private static AABB slotBox(SlotSpec spec) {
        if (spec.kind == SlotKind.SOCKET) {
            if (spec.width > 0 && spec.height > 0 && spec.depth > 0) {
                return new AABB(0, 0, 0, spec.width, spec.height, spec.depth);
            }
            return new AABB(-SOCKET_HALF, -SOCKET_HALF, -SOCKET_HALF, SOCKET_HALF, SOCKET_HALF, SOCKET_HALF);
        }
        return new AABB(0, 0, 0, spec.width, Math.max(spec.height, 1), spec.depth);
    }

    private static @Nullable ThingTarget bodyTarget(@Nullable Thing owner, Thing child, @Nullable String slot, Matrix4f toBlock, BlockPos block, Vec3 start, Vec3 end, @Nullable Entity entity) {
        PartType type = child.type();
        List<OrientedBox> boxes = new ArrayList<>();
        Hitboxes hitboxes = PartModules.HITBOXES.get(type);
        Shapes shapes = PartModules.SHAPES.get(type);
        if (hitboxes != null && !hitboxes.boxes().isEmpty()) {
            for (Hitbox hitbox : hitboxes.boxes()) {
                boxes.add(new OrientedBox(hitbox.box(), new Matrix4f(toBlock).mul(hitbox.transform())));
            }
        } else if (shapes != null && !shapes.boxes().isEmpty()) {
            for (AABB shape : shapes.boxes()) {
                boxes.add(new OrientedBox(shape, toBlock));
            }
        } else {
            boxes.add(new OrientedBox(new AABB(0, 0, 0, type.width(), child.boxHeight(), type.depth()), toBlock));
        }
        OrientedBox best = null;
        double bestDistance = Double.MAX_VALUE;
        Vec3 bestHit = null;
        for (OrientedBox box : boxes) {
            Vec3 hit = box.clip(start, end).orElse(null);
            if (hit != null && hit.distanceTo(start) / 16 < bestDistance) {
                best = box;
                bestHit = hit;
                bestDistance = hit.distanceTo(start) / 16;
            }
        }
        if (best == null) {
            return null;
        }
        return new ThingTarget(owner, child, slot, best, bestDistance, block, bestHit, entity);
    }

    private static double distance(OrientedBox box, Vec3 start, Vec3 end) {
        return box.clip(start, end).map(hit -> hit.distanceTo(start) / 16).orElse(Double.MAX_VALUE);
    }
}
