package xyz.volcanobay.empiric.client.content;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import xyz.volcanobay.empiric.api.content.DataEntity;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.content.DataHosts;

/**
 * Draws a data entity as the block or item its prototype names, stretched to its size.
 */
public class DataEntityRenderer extends EntityRenderer<DataEntity> {

    private final BlockRenderDispatcher blocks;
    private final ItemRenderer items;

    public DataEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blocks = context.getBlockRenderDispatcher();
        this.items = context.getItemRenderer();
        this.shadowRadius = 0.25f;
    }

    @Override
    public void render(DataEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        DataSettings settings = DataHosts.get(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        ResourceLocation appearance = settings == null ? null : ResourceLocation.tryParse(settings.string(DataSettings.ENTITY, DataSettings.APPEARANCE, ""));
        float width = entity.getBbWidth();
        float height = entity.getBbHeight();
        pose.pushPose();
        if (appearance != null && BuiltInRegistries.BLOCK.containsKey(appearance)) {
            pose.translate(-width / 2, 0, -width / 2);
            pose.scale(width, height, width);
            blocks.renderSingleBlock(BuiltInRegistries.BLOCK.get(appearance).defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        } else {
            ItemStack icon = appearance == null ? new ItemStack(Items.BARRIER) : new ItemStack(BuiltInRegistries.ITEM.get(appearance));
            pose.translate(0, height / 2, 0);
            pose.scale(height * 2, height * 2, height * 2);
            items.renderStatic(icon.isEmpty() ? new ItemStack(Items.BARRIER) : icon, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers, entity.level(), entity.getId());
        }
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(DataEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
