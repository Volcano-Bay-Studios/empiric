package xyz.volcanobay.empiric.api.oct;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.OctAttachment;
import xyz.volcanobay.empiric.api.attachment.StateBoundModule;
import xyz.volcanobay.empiric.core.module.Module;

public abstract class OctModule extends Module<OctAttachment> implements StateBoundModule {

    public final OctPos pos() {
        return attachment().pos();
    }

    public final Level level() {
        return attachment().level();
    }

    public final BlockState state() {
        return attachment().state();
    }
}
