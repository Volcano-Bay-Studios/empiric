package xyz.volcanobay.empiric.client.emissive;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;
import xyz.volcanobay.empiric.platform.ModCompat;

import java.io.IOException;
import java.util.List;

public final class ChunkGlow {

    private static final int EMISSIVE_SAMPLER = 3;
    private static List<SectionRenderDispatcher.RenderSection> sections = List.of();
    private static ShaderInstance shader;
    private static int shaderGeneration = -1;

    private ChunkGlow() {
    }

    public static void setSections(List<SectionRenderDispatcher.RenderSection> visibleSections) {
        sections = visibleSections;
    }

    public static void render(Vec3 camera, Matrix4fc viewMatrix, Matrix4fc projectionMatrix) {
        if (!EmissiveTextures.drawsFallback() || !GlowTarget.active()) {
            return;
        }
        ShaderInstance glow = shader();
        if (glow == null) {
            return;
        }
        Matrix4f view = new Matrix4f(viewMatrix);
        Matrix4f projection = new Matrix4f(projectionMatrix);
        GlowTarget.bind();
        RenderSystem.setShader(() -> glow);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderTexture(EMISSIVE_SAMPLER, EmissiveTextures.atlasTexture());
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11C.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        glow.setDefaultUniforms(VertexFormat.Mode.QUADS, view, projection, Minecraft.getInstance().getWindow());
        glow.apply();
        draw(RenderType.solid(), glow, camera, view, projection);
        draw(RenderType.cutoutMipped(), glow, camera, view, projection);
        draw(RenderType.cutout(), glow, camera, view, projection);
        glow.clear();
        VertexBuffer.unbind();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.setShaderTexture(EMISSIVE_SAMPLER, 0);
        GlowTarget.unbind();
    }

    private static void draw(RenderType renderType, ShaderInstance glow, Vec3 camera, Matrix4f view, Matrix4f projection) {
        for (SectionRenderDispatcher.RenderSection section : sections) {
            if (section.getCompiled().isEmpty(renderType)) {
                continue;
            }
            BlockPos origin = section.getOrigin();
            glow.CHUNK_OFFSET.set((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z));
            glow.CHUNK_OFFSET.upload();
            VertexBuffer buffer = section.getBuffer(renderType);
            buffer.bind();
            buffer.draw();
        }
        glow.CHUNK_OFFSET.set(0.0f, 0.0f, 0.0f);
        if (ModCompat.SABLE) {
            SableGlow.render(renderType, glow, camera, view, projection);
        }
    }

    private static ShaderInstance shader() {
        if (shaderGeneration != EmissiveTextures.generation()) {
            shaderGeneration = EmissiveTextures.generation();
            if (shader != null) {
                shader.close();
                shader = null;
            }
            try {
                shader = new ShaderInstance(Minecraft.getInstance().getResourceManager(), "empiric_chunk_glow", DefaultVertexFormat.BLOCK);
            } catch (IOException e) {
                Empiric.LOGGER.error("Could not load the chunk glow shader", e);
            }
        }
        return shader;
    }
}
