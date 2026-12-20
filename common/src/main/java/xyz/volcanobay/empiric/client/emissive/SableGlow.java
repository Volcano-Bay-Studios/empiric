package xyz.volcanobay.empiric.client.emissive;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder;
import dev.ryanhcode.sable.sublevel.render.dispatcher.FancySubLevelRenderDispatcher;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class SableGlow {

    private SableGlow() {
    }

    public static void render(RenderType renderType, ShaderInstance shader, Vec3 camera, Matrix4f view, Matrix4f projection) {
        SubLevelRenderDispatcher dispatcher = SubLevelRenderDispatcher.get();
        if (!(dispatcher instanceof FancySubLevelRenderDispatcher)) {
            return;
        }
        ClientSubLevelContainer container = (ClientSubLevelContainer) ((SubLevelContainerHolder) Minecraft.getInstance().level).sable$getPlotContainer();
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        dispatcher.renderSectionLayer(container.getAllSubLevels(), renderType, shader, camera.x, camera.y, camera.z, view, projection, partialTick);
    }
}
