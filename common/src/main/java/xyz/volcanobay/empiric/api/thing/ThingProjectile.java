package xyz.volcanobay.empiric.api.thing;

import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.registry.ClientRenderer;
import xyz.volcanobay.empiric.api.registry.EntityProps;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.registry.Ref;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A simple flying entity that carries a thing, such as a bullet. It flies in a straight line bent by gravity, tests
 * for blocks and entities along each tick's path, and on a hit fires {@link #HIT} on the thing with a record of type
 * {@link #HIT_RECORD}: {@code entity} (the entity hit, or null), {@code block} (the block's position as a vector, or
 * null), {@code at} (where it hit) and {@code owner} (who shot it, or null). The thing's graph decides what a hit does,
 * such as {@code hurt}. The tick after a hit, or after {@link #MAX_AGE} ticks, the projectile and whatever thing it
 * still carries end. Mods with their own ballistics can use their own entity instead.
 */
@Register("thing_projectile")
@ClientRenderer(NoopRenderer.class)
public class ThingProjectile extends Entity implements ThingCarrier {

    public static final Ref<EntityType<ThingProjectile>> TYPE = Ref.create();
    public static final String SLOT = "projectile";
    public static final String HIT = "hit";
    public static final String HIT_RECORD = "empiric:hit";
    public static final int MAX_AGE = 200;

    private static final SlotSpec POINT = BodyPoints.socket(SLOT, BodyAnchors.BODY, 0, 0, 0);
    private static final EntityDataAccessor<Float> GRAVITY = SynchedEntityData.defineId(ThingProjectile.class, EntityDataSerializers.FLOAT);

    private @Nullable UUID owner;
    private boolean hit;

    public ThingProjectile(EntityType<? extends ThingProjectile> type, Level level) {
        super(type, level);
    }

    @EntityProps
    static EntityType.Builder<ThingProjectile> props(EntityType.Builder<ThingProjectile> builder) {
        return builder.sized(0.25f, 0.25f).clientTrackingRange(8).updateInterval(1);
    }

    /**
     * Puts a thing in flight. Call it on the server's main thread.
     *
     * @param thing    A thing that is not in a thing or a root
     * @param velocity In blocks per tick
     * @param gravity  Blocks per tick taken from the vertical speed each tick
     * @return The projectile, or null if the thing couldn't be put in it
     */
    public static @Nullable ThingProjectile shoot(ServerLevel level, Thing thing, Vec3 at, Vec3 velocity, double gravity, @Nullable Entity owner) {
        ThingProjectile projectile = new ThingProjectile(TYPE.get(), level);
        projectile.setPos(at);
        projectile.setDeltaMovement(velocity);
        projectile.entityData.set(GRAVITY, (float) gravity);
        projectile.owner = owner == null ? null : owner.getUUID();
        projectile.face(velocity);
        if (!EntityThings.of(projectile).put(SLOT, thing)) {
            return null;
        }
        level.addFreshEntity(projectile);
        return projectile;
    }

    public @Nullable Thing thing() {
        EntityThingRoot root = EntityThings.find(this);
        return root == null ? null : root.get(SLOT);
    }

    public @Nullable Entity owner() {
        return owner != null && level() instanceof ServerLevel server ? server.getEntity(owner) : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GRAVITY, 0f);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        if (hit || tickCount > MAX_AGE) {
            end();
            return;
        }
        Vec3 from = position();
        Vec3 motion = getDeltaMovement();
        Vec3 to = from.add(motion);
        HitResult result = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (result.getType() != HitResult.Type.MISS) {
            to = result.getLocation();
        }
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level(), this, from, to, getBoundingBox().expandTowards(motion).inflate(1), this::canHit);
        if (entity != null) {
            result = entity;
        }
        if (result.getType() != HitResult.Type.MISS) {
            setPos(result.getLocation());
            hit(result);
            return;
        }
        setPos(to);
        setDeltaMovement(motion.add(0, -entityData.get(GRAVITY), 0));
        face(getDeltaMovement());
    }

    private boolean canHit(Entity entity) {
        return entity.isPickable() && !entity.isSpectator() && !entity.getUUID().equals(owner) && !(entity instanceof ThingProjectile);
    }

    private void hit(HitResult result) {
        hit = true;
        setDeltaMovement(Vec3.ZERO);
        Thing thing = thing();
        if (thing == null) {
            return;
        }
        Entity shooter = owner();
        Map<String, Object> fields = new HashMap<>();
        fields.put("entity", result instanceof EntityHitResult entity ? entity.getEntity() : null);
        fields.put("block", result instanceof BlockHitResult block ? Vec3.atLowerCornerOf(block.getBlockPos()) : null);
        fields.put("at", result.getLocation());
        fields.put("owner", shooter);
        GraphBehaviors.fire(thing, HIT, shooter instanceof Player player ? player : null, new CircuitRecord(HIT_RECORD, fields));
    }

    // The thing ends with the projectile instead of dropping as an item
    private void end() {
        EntityThingRoot root = EntityThings.find(this);
        Thing thing = root == null ? null : root.take(SLOT);
        if (thing != null) {
            ThingSystem.destroy(thing);
        }
        discard();
    }

    private void face(Vec3 motion) {
        if (motion.lengthSqr() < 1.0E-8) {
            return;
        }
        setYRot((float) Math.toDegrees(Math.atan2(-motion.x, motion.z)));
        setXRot((float) Math.toDegrees(Math.atan2(-motion.y, motion.horizontalDistance())));
        yRotO = getYRot();
        xRotO = getXRot();
    }

    @Override
    public Map<String, SlotSpec> carriedPoints() {
        return Map.of(SLOT, POINT);
    }

    // The thing's +z points along the flight
    @Override
    public Matrix4f carriedFrame(SlotSpec point, float partialTick) {
        return new Matrix4f().rotateY((float) Math.toRadians(-getViewYRot(partialTick))).rotateX((float) Math.toRadians(getViewXRot(partialTick)));
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        hit = tag.getBoolean("hit");
        entityData.set(GRAVITY, tag.getFloat("gravity"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) {
            tag.putUUID("owner", owner);
        }
        tag.putBoolean("hit", hit);
        tag.putFloat("gravity", entityData.get(GRAVITY));
    }
}
