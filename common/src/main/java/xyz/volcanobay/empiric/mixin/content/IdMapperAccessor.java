package xyz.volcanobay.empiric.mixin.content;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.core.IdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(IdMapper.class)
public interface IdMapperAccessor<T> {

    @Accessor("nextId")
    void empiric$setNextId(int nextId);

    @Accessor("tToId")
    Reference2IntMap<T> empiric$ids();

    @Accessor("idToT")
    List<T> empiric$values();
}
