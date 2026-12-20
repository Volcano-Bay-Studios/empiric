package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.system.InspectorSystem;

/**
 * {@code /empiric inspect} opens the module inspector on what the player looks at, or on a named block, entity, the
 * level or the server.
 */
public final class InspectCommands {

    private static final double REACH = 16;

    private InspectCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("inspect")
                .executes(InspectCommands::looked)
                .then(Commands.literal("block").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(context -> open(context, InspectorSystem.block(BlockPosArgument.getLoadedBlockPos(context, "pos"), "block")))))
                .then(Commands.literal("block_entity").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(context -> open(context, InspectorSystem.block(BlockPosArgument.getLoadedBlockPos(context, "pos"), "block_entity")))))
                .then(Commands.literal("chunk").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(context -> open(context, InspectorSystem.block(BlockPosArgument.getLoadedBlockPos(context, "pos"), "chunk")))))
                .then(Commands.literal("entity").then(Commands.argument("entity", EntityArgument.entity())
                        .executes(context -> open(context, InspectorSystem.entity(EntityArgument.getEntity(context, "entity"))))))
                .then(Commands.literal("level").executes(context -> open(context, InspectorSystem.simple("level"))))
                .then(Commands.literal("server").executes(context -> open(context, InspectorSystem.simple("server"))));
    }

    private static int looked(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(REACH));
        HitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        Vec3 limit = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
        AABB area = player.getBoundingBox().expandTowards(limit.subtract(eye)).inflate(1);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(player, eye, limit, area, entity -> !entity.isSpectator() && entity.isPickable(), eye.distanceToSqr(limit));
        DataNode target;
        if (entityHit != null) {
            Entity entity = entityHit.getEntity();
            target = InspectorSystem.entity(entity);
        } else if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            String kind = player.level().getBlockEntity(blockHit.getBlockPos()) != null ? "block_entity" : "block";
            target = InspectorSystem.block(blockHit.getBlockPos(), kind);
        } else {
            target = InspectorSystem.simple("level");
        }
        return open(context, target);
    }

    private static int open(CommandContext<CommandSourceStack> context, DataNode target) throws CommandSyntaxException {
        InspectorSystem.open(context.getSource().getPlayerOrException(), target);
        return 1;
    }
}
