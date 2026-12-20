package xyz.volcanobay.empiric.client.emissive;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;

public final class EmissiveItemRenderType extends RenderType {

    private static final ResourceLocation SHADER = Empiric.id("item_emissive");
    private static final int EMISSIVE_SAMPLER = 3;
    private static final RenderType INSTANCE = new EmissiveItemRenderType();
    private static boolean glow;

    private EmissiveItemRenderType() {
        super("empiric_item_emissive", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, false, false, EmissiveItemRenderType::setup, EmissiveItemRenderType::clear);
    }

    public static RenderType get() {
        return INSTANCE;
    }

    // Drawing with a shader that failed to compile would crash.
    public static boolean ready() {
        return VeilRenderSystem.renderer().getShaderManager().getShader(SHADER) != null;
    }

    private static void setup() {
        ShaderProgram program = VeilRenderSystem.setShader(SHADER);
        glow = GlowTarget.active();
        if (program != null) {
            program.getUniformSafe("Linear").setFloat(glow ? 1.0f : 0.0f);
        }
        if (glow) {
            GlowTarget.bind();
        }
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderTexture(EMISSIVE_SAMPLER, EmissiveTextures.atlasTexture());
        ADDITIVE_TRANSPARENCY.setupRenderState();
        LEQUAL_DEPTH_TEST.setupRenderState();
        CULL.setupRenderState();
        COLOR_WRITE.setupRenderState();
    }

    private static void clear() {
        COLOR_WRITE.clearRenderState();
        CULL.clearRenderState();
        LEQUAL_DEPTH_TEST.clearRenderState();
        ADDITIVE_TRANSPARENCY.clearRenderState();
        RenderSystem.setShaderTexture(EMISSIVE_SAMPLER, 0);
        if (glow) {
            GlowTarget.unbind();
        }
    }
}
