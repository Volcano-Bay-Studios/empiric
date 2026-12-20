package xyz.volcanobay.empiric.api.module;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleId;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A module type for attachments that belong to a holder object, like a chunk, a level or an entity. The kind constants
 * ({@link #CHUNK}, {@link #LEVEL}, {@link #BLOCK_ENTITY}, {@link #ENTITY}, {@link #SERVER}, {@link #TYPE}) make the builders, and the
 * module is then read with {@code TYPE.get(holder)}.
 *
 * @param <H> the holder, like {@code LevelChunk}
 */
public class HolderModuleType<M extends Module<A>, A extends Attachment, H> extends ModuleType<M, A> {

    public static final Kind<ChunkAttachment, LevelChunk> CHUNK = new Kind<>(() -> EmpiricAttachments.CHUNK, ChunkAttachment::of);
    public static final Kind<LevelAttachment, Level> LEVEL = new Kind<>(() -> EmpiricAttachments.LEVEL, LevelAttachment::of);
    public static final Kind<BlockEntityAttachment, BlockEntity> BLOCK_ENTITY = new Kind<>(() -> EmpiricAttachments.BLOCK_ENTITY, BlockEntityAttachment::of);
    public static final Kind<EntityAttachment, Entity> ENTITY = new Kind<>(() -> EmpiricAttachments.ENTITY, EntityAttachment::of);

    /**
     * Its holder is a {@code MinecraftServer}, or a level for that level's side.
     */
    public static final Kind<ServerAttachment, Object> SERVER = new Kind<>(() -> EmpiricAttachments.SERVER, holder -> holder instanceof Level level ? ServerAttachment.of(level) : ServerAttachment.of(Side.SERVER));

    /**
     * Type modules hold config every instance of a type shares, read from the prototype and never saved or synced. Its holder
     * is a block, a block state or another type, see {@link TypeAttachment#of(Object)}. Type modules are never attached,
     * only read with {@code get}.
     */
    public static final Kind<TypeAttachment, Object> TYPE = new Kind<>(() -> EmpiricAttachments.TYPE, TypeAttachment::of);

    private final Function<H, A> attachments;

    protected HolderModuleType(ModuleType.Builder<M, A, ?> builder, Function<H, A> attachments) {
        super(builder);
        this.attachments = attachments;
    }

    public M get(H holder) {
        return get(attachments.apply(holder));
    }

    public M attach(H holder) {
        return attach(attachments.apply(holder));
    }

    public boolean detach(H holder) {
        return detach(attachments.apply(holder));
    }

    /**
     * Copies this module from one holder to another, replacing the module there. The target has to be loaded. Only
     * persistent attachments, like entities, can copy.
     */
    public M copy(H from, H to) {
        A source = attachments.apply(from);
        A target = attachments.apply(to);
        if (get(source) == null || !(source instanceof PersistentAttachment persistentSource) || !(target instanceof PersistentAttachment persistentTarget) || !persistentTarget.isActive()) {
            return null;
        }
        detach(target);
        WorldModuleSystem.copy(persistentSource, persistentTarget, type -> type == this);
        return get(target);
    }

    public record Kind<A extends Attachment, H>(Supplier<AttachmentType<A, ?>> type, Function<H, A> attachments) {

        public <M extends Module<A>> Builder<M, A, H> builder(ResourceLocation id, Class<M> moduleClass, Supplier<M> factory) {
            return new Builder<>(id::toString, moduleClass, this, factory);
        }

        public <M extends Module<A>> Builder<M, A, H> builder(Class<M> moduleClass, Supplier<M> factory) {
            return new Builder<>(null, moduleClass, this, factory);
        }
    }

    public static final class Builder<M extends Module<A>, A extends Attachment, H> extends ModuleType.Builder<M, A, HolderModuleType<M, A, H>> {

        private Builder(ModuleId id, Class<M> moduleClass, Kind<A, H> kind, Supplier<M> factory) {
            super(id, moduleClass, kind.type().get(), factory, builder -> new HolderModuleType<>(builder, kind.attachments()));
        }
    }
}
