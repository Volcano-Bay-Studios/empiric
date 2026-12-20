package xyz.volcanobay.empiric.mixin.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.api.behavior.ItemRenderBehavior;
import xyz.volcanobay.empiric.api.behavior.item.ItemRenderContext;
import xyz.volcanobay.empiric.client.ItemModuleCache;
import xyz.volcanobay.empiric.client.StateItemModels;
import xyz.volcanobay.empiric.client.emissive.EmissiveItemLayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

@Mixin(ItemRenderer.class)
public class ItemRendererMixin {

    @Unique
    private final Deque<Boolean> empiric$pushed = new ArrayDeque<>();
    @Unique
    private final Deque<MultiBufferSource> empiric$buffers = new ArrayDeque<>();

    @Inject(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V", at = @At("HEAD"), cancellable = true)
    private void empiric$beforeRender(ItemStack stack, ItemDisplayContext displayContext, boolean leftHand, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        empiric$buffers.push(buffers);
        List<ItemRenderBehavior> renderers = ItemModuleCache.renderers(stack);
        if (renderers.isEmpty()) {
            empiric$pushed.push(false);
            return;
        }
        poseStack.pushPose();
        ItemRenderContext context = new ItemRenderContext(stack, displayContext, leftHand, poseStack, buffers, light, overlay, model);
        for (ItemRenderBehavior renderer : renderers) {
            renderer.renderItem(context);
        }
        if (context.cancelled()) {
            poseStack.popPose();
            empiric$buffers.pop();
            ci.cancel();
            return;
        }
        empiric$pushed.push(true);
    }

    @Inject(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V", at = @At("RETURN"))
    private void empiric$afterRender(ItemStack stack, ItemDisplayContext displayContext, boolean leftHand, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (!empiric$pushed.isEmpty() && empiric$pushed.pop()) {
            poseStack.popPose();
        }
        if (!empiric$buffers.isEmpty()) {
            empiric$buffers.pop();
        }
    }

    @Inject(method = "renderModelLists", at = @At("TAIL"))
    private void empiric$emissiveLayer(BakedModel model, ItemStack stack, int light, int overlay, PoseStack poseStack, VertexConsumer buffer, CallbackInfo ci) {
        MultiBufferSource buffers = empiric$buffers.peek();
        if (buffers != null) {
            EmissiveItemLayer.render(model, poseStack, buffers);
        }
    }

    @Inject(method = "getModel", at = @At("RETURN"), cancellable = true)
    private void empiric$stateItemModel(ItemStack stack, @Nullable Level level, @Nullable LivingEntity entity, int seed, CallbackInfoReturnable<BakedModel> cir) {
        BakedModel model = StateItemModels.modelFor(stack, level != null ? level : Minecraft.getInstance().level);
        if (model != null) {
            cir.setReturnValue(model);
        }
    }
}
