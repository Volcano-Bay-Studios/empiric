package xyz.volcanobay.empiric.api.content;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.EntityEvents;
import xyz.volcanobay.empiric.content.DataHosts;

/**
 * An entity type registered from a prototype. It is an object that falls, slides and breaks when hit, sized as its
 * prototype says, and it raises {@link EntityEvents} on the server.
 */
public class DataEntity extends Entity {

    public DataEntity(EntityType<? extends DataEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected Component getTypeName() {
        Component name = DataSpawnItem.name(DataHosts.get(BuiltInRegistries.ENTITY_TYPE.getKey(getType())));
        return name == null ? super.getTypeName() : name;
    }

    @Override
    protected double getDefaultGravity() {
        return 0.04;
    }

    @Override
    public void tick() {
        super.tick();
        applyGravity();
        move(MoverType.SELF, getDeltaMovement());
        Vec3 motion = getDeltaMovement().scale(0.98);
        setDeltaMovement(onGround() ? motion.multiply(0.7, -0.5, 0.7) : motion);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && !isInvulnerableTo(source)
                && EmpiricEvents.raise(this, new EntityEvents.Hurt(this, source, amount)).isCancelled()) {
            return false;
        }
        if (isInvulnerableTo(source)) {
            return false;
        }
        if (!level().isClientSide && !isRemoved()) {
            discard();
        }
        return true;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide()) {
            EmpiricEvents.raise(this, new EntityEvents.Removed(this, reason));
        }
        super.remove(reason);
    }
}
