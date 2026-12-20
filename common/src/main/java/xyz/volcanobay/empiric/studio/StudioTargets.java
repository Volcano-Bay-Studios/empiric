package xyz.volcanobay.empiric.studio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntryType;

/**
 * Finds what a player means by "edit this": the prototype of the entity or block they look at, or of the item they
 * hold. When there is none, Studio opens a new prototype that targets it.
 */
public final class StudioTargets {

    private static final double REACH = 8;

    private StudioTargets() {
    }

    /**
     * An entry to open.
     *
     * @param template the content of a new entry when none exists with the id, or null for an empty one
     */
    public record Target(DataEntryType<?> type, String id, DataNode template) {
    }

    public static Target find(ServerPlayer player) {
        HitResult hit = lookedAt(player);
        if (hit instanceof EntityHitResult entity) {
            return forEntity(entity.getEntity());
        }
        if (hit instanceof BlockHitResult block) {
            return forBlock(player, block.getBlockPos());
        }
        return forItem(player.getMainHandItem());
    }

    /**
     * The entity or block the player looks at within reach, entities first when nearer, or null.
     */
    public static HitResult lookedAt(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1);
        Vec3 end = eye.add(look.scale(REACH));
        HitResult block = player.pick(REACH, 1, false);
        double blockDistance = block.getType() == HitResult.Type.MISS ? REACH * REACH : block.getLocation().distanceToSqr(eye);
        AABB area = player.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, eye, end, area, other -> !other.isSpectator() && other.isPickable(), blockDistance);
        if (entity != null) {
            return entity;
        }
        return block.getType() == HitResult.Type.BLOCK ? block : null;
    }

    /**
     * Gives what the player looks at the prototype's modules, as {@code /empiric prototypes apply} does.
     */
    public static String tryOn(ServerPlayer player, Prototype prototype) {
        HitResult hit = lookedAt(player);
        if (hit instanceof EntityHitResult entity) {
            int added = Prototypes.apply(EntityAttachment.of(entity.getEntity()), prototype);
            return "Gave " + entity.getEntity().getName().getString() + " " + added + " module" + (added == 1 ? "" : "s") + ". Modules it had already keep their values";
        }
        if (hit instanceof BlockHitResult block) {
            BlockPos pos = block.getBlockPos();
            int added = Prototypes.apply(BlockAttachment.get(player.level(), pos), prototype);
            return "Gave the block at " + pos.toShortString() + " " + added + " module" + (added == 1 ? "" : "s") + ". Modules it had already keep their values";
        }
        return "Look at a block or entity before opening Studio to try a prototype on it";
    }

    private static Target forEntity(Entity entity) {
        DataEntry<Prototype> entry = Prototypes.find(EntityAttachment.of(entity));
        if (entry != null) {
            return new Target(Prototypes.TYPE, entry.id(), null);
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return newPrototype(id, "entities");
    }

    private static Target forBlock(ServerPlayer player, BlockPos pos) {
        BlockState state = player.level().getBlockState(pos);
        DataEntry<Prototype> entry = Prototypes.find(BlockAttachment.get(player.level(), pos));
        if (entry != null) {
            return new Target(Prototypes.TYPE, entry.id(), null);
        }
        return newPrototype(BuiltInRegistries.BLOCK.getKey(state.getBlock()), "blocks");
    }

    private static Target forItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof BlockItem item) {
            DataEntry<Prototype> entry = Prototypes.findForBlock(item.getBlock());
            if (entry != null) {
                return new Target(Prototypes.TYPE, entry.id(), null);
            }
            return newPrototype(BuiltInRegistries.BLOCK.getKey(item.getBlock()), "blocks");
        }
        return null;
    }

    private static Target newPrototype(ResourceLocation target, String key) {
        DataNode template = DataNode.object();
        DataNode list = DataNode.array();
        list.add(DataNode.of(target.toString()));
        template.put(key, list);
        template.put("modules", DataNode.object());
        return new Target(Prototypes.TYPE, target.toString(), template);
    }

    /**
     * Opens Studio on the entry's file in the pack the game uses, or on a new file in the player's editing pack.
     */
    public static void open(ServerPlayer player, Target target) {
        String category = target.type().directory();
        String path = StudioIndex.path(category, target.id());
        String winner = StudioIndex.winner(StudioIndex.packs(player.server), path);
        DataNode event = DataNode.object();
        if (winner != null) {
            event.put("pack", DataNode.of(winner));
            event.put("path", DataNode.of(path));
        } else {
            DataNode create = DataNode.object();
            create.put("category", DataNode.of(category));
            create.put("id", DataNode.of(target.id()));
            create.put("content", target.template() == null ? DataNode.object() : target.template());
            event.put("create", create);
        }
        StudioSystem.open(player, event);
    }
}
