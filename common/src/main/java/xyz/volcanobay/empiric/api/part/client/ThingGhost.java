package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.BodyPoints;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingPlace;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.api.thing.ThingSlots;

import java.util.UUID;

/**
 * Draws a faded copy of a thing, with what is in its slots, where a drag would put it, or a red one where it doesn't
 * fit. Either call {@link #show} each tick the ghost should be seen and Empiric draws it, or draw it yourself with
 * {@link #render} in a world render hook after entities. A block place draws the faded block. A hand place draws
 * nothing.
 */
public final class ThingGhost {

    private static final int FADED = 0x80ffffff;
    private static final int REFUSED = 0x70ff3030;
    private static final int SHOWN_TICKS = 2;

    private static final UUID GHOST = new UUID(0, 2);

    private static @Nullable Shown shown;

    private ThingGhost() {
    }

    private record Shown(Thing thing, ThingPlace place, boolean fits, long until) {
    }

    /**
     * Shows the ghost for the next two ticks. Call it every tick while dragging.
     */
    public static void show(Thing thing, ThingPlace place, boolean fits) {
        Level level = Minecraft.getInstance().level;
        shown = level == null ? null : new Shown(thing, place, fits, level.getGameTime() + SHOWN_TICKS);
    }

    public static void clear() {
        shown = null;
    }

    /**
     * Draws the ghost given to {@link #show}, if it is still shown. Empiric calls it.
     */
    public static void renderShown(Vec3 camera) {
        Shown ghost = shown;
        Level level = Minecraft.getInstance().level;
        if (ghost == null || level == null) {
            return;
        }
        if (level.getGameTime() > ghost.until()) {
            shown = null;
            return;
        }
        render(ghost.thing(), ghost.place(), ghost.fits(), camera);
    }

    /**
     * Draws a ghost of the thing at the place this frame.
     *
     * @param camera World position of the camera
     */
    public static void render(Thing thing, ThingPlace place, boolean fits, Vec3 camera) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        PoseStack pose = poseAt(level, thing, place, camera);
        if (pose == null) {
            return;
        }
        Vector3f origin = pose.last().pose().transformPosition(0, 0, 0, new Vector3f());
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(camera.x + origin.x, camera.y + origin.y, camera.z + origin.z));
        PartRendering.setGhost(fits ? FADED : REFUSED);
        try {
            if (place instanceof ThingPlace.AsBlock) {
                renderBlock(thing, pose, light, fits ? FADED : REFUSED);
                return;
            }
            Piece view = place instanceof ThingPlace.InGrid grid ? ghostPiece(thing, grid.spot().normalized()) : Piece.viewOf(thing);
            PartRenderers.of(thing.type()).render(view, pose, light, OverlayTexture.NO_OVERLAY, false);
            PartRenderer.renderChildren(thing, pose, light, OverlayTexture.NO_OVERLAY);
        } finally {
            PartRendering.setGhost(0xFFFFFFFF);
        }
    }

    private static void renderBlock(Thing thing, PoseStack pose, int light, int tint) {
        Block block = BlockThings.blockOf(thing.type());
        if (block != null) {
            Minecraft minecraft = Minecraft.getInstance();
            MultiBufferSource.BufferSource source = minecraft.renderBuffers().bufferSource();
            RenderType type = Sheets.translucentCullBlockSheet();
            MultiBufferSource tinted = requested -> new TintedConsumer(source.getBuffer(type), tint);
            minecraft.getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, tinted, light, OverlayTexture.NO_OVERLAY);
            source.endBatch(type);
        }
        PartRenderer.renderChildren(thing, pose, light, OverlayTexture.NO_OVERLAY);
    }

    private static final class TintedConsumer implements VertexConsumer {

        private final VertexConsumer delegate;
        private final int tint;

        private TintedConsumer(VertexConsumer delegate, int tint) {
            this.delegate = delegate;
            this.tint = tint;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor(red * (tint >> 16 & 0xFF) / 255, green * (tint >> 8 & 0xFF) / 255, blue * (tint & 0xFF) / 255, alpha * (tint >>> 24) / 255);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }

    private static @Nullable PoseStack poseAt(Level level, Thing thing, ThingPlace place, Vec3 camera) {
        return switch (place) {
            case ThingPlace.InGrid grid -> {
                Spot spot = grid.spot().normalized();
                yield PlacementPreview.at(level, camera, ghostPiece(thing, spot), spot.host());
            }
            case ThingPlace.InSlot slot -> {
                ThingRoot root = slot.parent().root();
                SlotSpec spec = ThingSlots.get(slot.parent().type(), slot.slot());
                if (root == null || spec == null) {
                    yield null;
                }
                yield inBlock(root.anchor(), slot.parent().toRootPixels().mul(Thing.slotFrame(spec, slot.pose(), thing.type())), camera);
            }
            case ThingPlace.OnBody body -> {
                Entity entity = body.entity();
                SlotSpec point = BodyPoints.get(entity, body.point());
                if (point == null) {
                    yield null;
                }
                Matrix4f matrix = EntityThingRoot.pointFrame(entity, point, thing.type(), body.pose(), 1);
                Vec3 position = entity.position();
                PoseStack pose = new PoseStack();
                pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
                pose.mulPose(new Matrix4f(matrix).setTranslation(matrix.m30() / 16f, matrix.m31() / 16f, matrix.m32() / 16f));
                yield pose;
            }
            case ThingPlace.AsBlock block -> {
                PoseStack pose = new PoseStack();
                pose.translate(block.pos().getX() - camera.x, block.pos().getY() - camera.y, block.pos().getZ() - camera.z);
                yield pose;
            }
            case ThingPlace.InHand hand -> null;
        };
    }

    private static Piece ghostPiece(Thing thing, Spot spot) {
        return new Piece(GHOST, thing.type(), spot.x(), spot.y(), spot.z(), spot.rotation(), spot.turn(), spot.face(), thing.stack());
    }

    private static PoseStack inBlock(BlockPos anchor, Matrix4f pixels, Vec3 camera) {
        PoseStack pose = new PoseStack();
        pose.translate(anchor.getX() - camera.x, anchor.getY() - camera.y, anchor.getZ() - camera.z);
        pose.mulPose(new Matrix4f(pixels).setTranslation(pixels.m30() / 16f, pixels.m31() / 16f, pixels.m32() / 16f));
        return pose;
    }
}
