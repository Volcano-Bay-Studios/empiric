package xyz.volcanobay.empiric.client.emissive;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;

public final class GlowTarget {

    private static boolean inLevel;
    private static int previous;
    private static final int[] VIEWPORT = new int[4];

    private GlowTarget() {
    }

    public static void setInLevel(boolean value) {
        inLevel = value;
    }

    // Glow is skipped when a target is set and the level is drawing, but into something other than the main target (a mod's
    // own pass, such as a shadow map) or the named framebuffer doesn't exist this frame
    public static boolean missing() {
        return inLevel && EmissiveTextures.glowTarget() != null && (target() == null || !drawingMain());
    }

    // Glow goes into the target while the level draws into the main target. Outside the level render, such as in screens, it
    // draws into the main target as it does with no target set
    public static boolean active() {
        return inLevel && target() != null && drawingMain();
    }

    public static void bind() {
        previous = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, VIEWPORT);
        AdvancedFbo target = target();
        AdvancedFbo.getMainFramebuffer().resolveToAdvancedFbo(target, GL11C.GL_DEPTH_BUFFER_BIT, GL11C.GL_NEAREST);
        target.bind(true);
    }

    public static void unbind() {
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, previous);
        RenderSystem.viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
    }

    private static boolean drawingMain() {
        return GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == Minecraft.getInstance().getMainRenderTarget().frameBufferId;
    }

    @Nullable
    private static AdvancedFbo target() {
        ResourceLocation name = EmissiveTextures.glowTarget();
        if (name == null) {
            return null;
        }
        return VeilRenderSystem.renderer().getFramebufferManager().getFramebuffer(name);
    }
}
