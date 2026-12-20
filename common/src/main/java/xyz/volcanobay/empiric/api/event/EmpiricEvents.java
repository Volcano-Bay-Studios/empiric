package xyz.volcanobay.empiric.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.BlockEntityAttachment;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

/**
 * Raises directed events on game objects. Each call goes to the modules on the object that have a {@code @Subscribe}
 * method for the payload's class, or listen to its {@code ModuleEvent.of(Class)}, in their order. Call these on the
 * thread that owns the object, normally the main thread.
 */
public final class EmpiricEvents {

    private EmpiricEvents() {
    }

    /**
     * Raises on any attachment.
     *
     * @return the payload
     */
    public static <E> E raise(Attachment attachment, E payload) {
        return EmpiricCore.modules().raise(attachment, payload);
    }

    /**
     * Raises on the block's modules, then on its block entity's modules unless a handler cancelled the event. A block
     * without modules is skipped without creating its attachment.
     *
     * @return the payload
     */
    public static <E> E raise(Level level, BlockPos pos, E payload) {
        BlockAttachment block = BlockAttachment.find(level, pos);
        if (block != null) {
            raise(block, payload);
            if (payload instanceof CancellableEvent cancellable && cancellable.isCancelled()) {
                return payload;
            }
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity != null) {
            raise(BlockEntityAttachment.of(blockEntity), payload);
        }
        return payload;
    }

    /**
     * Raises on the entity's modules.
     *
     * @return the payload
     */
    public static <E> E raise(Entity entity, E payload) {
        return raise(EntityAttachment.of(entity), payload);
    }
}
