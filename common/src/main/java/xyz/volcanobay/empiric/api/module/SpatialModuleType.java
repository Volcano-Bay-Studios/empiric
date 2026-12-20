package xyz.volcanobay.empiric.api.module;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.attachment.OctAttachment;
import xyz.volcanobay.empiric.api.attachment.SpatialAttachment;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleId;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.system.BlockModuleSystem;
import xyz.volcanobay.empiric.system.OctModuleSystem;

import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A module type for attachments at a position in a level, either a block ({@link #BLOCK}) or one octant of a block
 * ({@link #OCT}). The module is read with {@code TYPE.get(level, pos)}. Detaching prunes an attachment left empty.
 *
 * @param <P> the position, like {@code BlockPos}
 */
public class SpatialModuleType<M extends Module<A>, A extends SpatialAttachment, P> extends ModuleType<M, A> {

    public static final Kind<BlockAttachment, BlockPos> BLOCK = new Kind<>(() -> EmpiricAttachments.BLOCK, BlockModuleSystem::find, BlockModuleSystem::get, BlockModuleSystem::prune);
    public static final Kind<OctAttachment, OctPos> OCT = new Kind<>(() -> EmpiricAttachments.OCT, OctModuleSystem::find, OctModuleSystem::get, OctModuleSystem::prune);

    private final Kind<A, P> kind;

    protected SpatialModuleType(ModuleType.Builder<M, A, ?> builder, Kind<A, P> kind) {
        super(builder);
        this.kind = kind;
    }

    public M get(Level level, P pos) {
        return get(kind.find().apply(level, pos));
    }

    public M attach(Level level, P pos) {
        if (!isEnabled()) {
            throw new IllegalStateException(this + " isn't enabled, a mod has to subscribe to it first");
        }
        return attach(kind.get().apply(level, pos));
    }

    public boolean detach(Level level, P pos) {
        return detach(kind.find().apply(level, pos));
    }

    @Override
    public boolean detach(A attachment) {
        boolean detached = super.detach(attachment);
        if (attachment != null) {
            kind.prune().accept(attachment);
        }
        return detached;
    }

    public record Kind<A extends SpatialAttachment, P>(Supplier<AttachmentType<A, ?>> type, BiFunction<Level, P, A> find, BiFunction<Level, P, A> get, Consumer<A> prune) {

        public <M extends Module<A>> Builder<M, A, P> builder(ResourceLocation id, Class<M> moduleClass, Supplier<M> factory) {
            return new Builder<>(id::toString, moduleClass, this, factory);
        }

        public <M extends Module<A>> Builder<M, A, P> builder(Class<M> moduleClass, Supplier<M> factory) {
            return new Builder<>(null, moduleClass, this, factory);
        }
    }

    public static final class Builder<M extends Module<A>, A extends SpatialAttachment, P> extends ModuleType.Builder<M, A, SpatialModuleType<M, A, P>> {

        private Builder(ModuleId id, Class<M> moduleClass, Kind<A, P> kind, Supplier<M> factory) {
            super(id, moduleClass, kind.type().get(), factory, builder -> new SpatialModuleType<>(builder, kind));
        }
    }
}
