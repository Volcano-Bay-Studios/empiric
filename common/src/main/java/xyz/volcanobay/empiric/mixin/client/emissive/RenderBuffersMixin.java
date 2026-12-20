package xyz.volcanobay.empiric.mixin.client.emissive;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import xyz.volcanobay.empiric.client.emissive.EmissiveItemRenderType;

import java.util.SequencedMap;

// Put last, so the glow is drawn after the items it lights up even when their buffers are drawn late too.
@Mixin(RenderBuffers.class)
public class RenderBuffersMixin {

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource;immediateWithBuffers(Ljava/util/SequencedMap;Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;)Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"), index = 0)
    private SequencedMap<RenderType, ByteBufferBuilder> empiric$addEmissiveBuffer(SequencedMap<RenderType, ByteBufferBuilder> buffers) {
        RenderType type = EmissiveItemRenderType.get();
        buffers.put(type, new ByteBufferBuilder(type.bufferSize()));
        return buffers;
    }
}
