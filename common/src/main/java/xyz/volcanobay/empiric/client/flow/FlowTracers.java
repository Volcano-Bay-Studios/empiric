package xyz.volcanobay.empiric.client.flow;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.quasar.particle.ParticleEmitter;
import foundry.veil.api.quasar.particle.ParticleSystemManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;
import xyz.volcanobay.empiric.system.EntityDragSystem;

import java.util.*;

/**
 * Runs the flow tracer particles on the client. The debug view seeds them in the moving cells near the player, and each
 * tracer block the server sends gets an emitter that lasts while the server keeps sending it.
 */
public final class FlowTracers {

    public static final ClientFlowField FIELD = new ClientFlowField(FlowTracers::isSolid);

    private static final ResourceLocation EMITTER = Empiric.id("flow_tracer");
    private static final int VIEW_EMITTERS = 8;
    private static final int VIEW_TRAILS = 150;
    private static final int EMPTY_GRACE = 40;
    private static final double VIEW_RANGE = 32;
    private static final int BLOCK_TIMEOUT = 15;
    private static final double BLOCK_SPREAD = 0.25;

    private static final List<ParticleEmitter> VIEW = new ArrayList<>();
    private static final List<FlowTrail> TRAILS = new ArrayList<>();
    private static final Map<BlockPos, Source> BLOCKS = new HashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final Vector3d POINT = new Vector3d();
    private static ClientLevel level;
    private static boolean seeding;
    private static int ticks;
    private static int emptySince = -1;

    private FlowTracers() {
    }

    public static void apply(FlowFieldS2CPacket packet) {
        seeding = packet.seed();
        for (FlowFieldS2CPacket.Source source : packet.sources()) {
            block(source);
        }
        if (!packet.cells().isEmpty()) {
            emptySince = -1;
            FIELD.update(packet.cells());
            return;
        }
        if (!seeding && packet.sources().isEmpty()) {
            FIELD.clear();
            emptySince = -1;
        } else if (emptySince < 0) {
            emptySince = ticks;
        }
    }

    private static void block(FlowFieldS2CPacket.Source block) {
        double turbulence = block.turbulence();
        Source source = BLOCKS.get(block.pos());
        if (source == null || source.turbulence != turbulence || source.emitter.isRemoved()) {
            if (source != null) {
                source.emitter.remove();
            }
            ParticleEmitter emitter = create(turbulence, false);
            if (emitter == null) {
                return;
            }
            source = new Source(emitter, turbulence);
            BLOCKS.put(block.pos().immutable(), source);
        }
        source.seen = ticks;
        source.interval = Math.max(1, block.interval());
        source.face.set(block.x(), block.y(), block.z());
    }

    public static void clientTick() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            level = current;
            clear();
        }
        if (current == null) {
            return;
        }
        ticks++;
        if (emptySince >= 0 && ticks - emptySince > EMPTY_GRACE) {
            FIELD.clear();
            emptySince = -1;
        }
        FIELD.tick();
        TRAILS.removeIf(trail -> !trail.tick());
        tickView();
        Iterator<Source> sources = BLOCKS.values().iterator();
        while (sources.hasNext()) {
            Source source = sources.next();
            if (ticks - source.seen > BLOCK_TIMEOUT) {
                source.emitter.remove();
                sources.remove();
                continue;
            }
            boolean due = ticks % source.interval == 0;
            source.emitter.setCount(due ? 1 : 0);
            source.emitter.setPosition(source.face.x + spread(), source.face.y + spread(), source.face.z + spread());
        }
    }

    private static void tickView() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!seeding || player == null) {
            removeView();
            return;
        }
        if (FIELD.isEmpty() || emptySince >= 0) {
            for (ParticleEmitter emitter : VIEW) {
                emitter.setCount(0);
            }
            return;
        }
        while (VIEW.size() < VIEW_EMITTERS) {
            ParticleEmitter emitter = create(FlowTracer.Settings.DEFAULT.turbulence(), true);
            if (emitter == null) {
                return;
            }
            VIEW.add(emitter);
        }
        Vector3d around = new Vector3d(player.getX(), player.getY(), player.getZ());
        int live = 0;
        for (FlowTrail trail : TRAILS) {
            if (trail.isAlive() && trail.speedColor()) {
                live++;
            }
        }
        for (ParticleEmitter emitter : VIEW) {
            if (live++ < VIEW_TRAILS && FIELD.randomPoint(around, VIEW_RANGE, EntityDragSystem.CALM, RANDOM, POINT)) {
                emitter.setPosition(POINT);
                emitter.setCount(1);
            } else {
                emitter.setCount(0);
            }
        }
    }

    /**
     * The trails to draw, including ones still shrinking after their tracer is gone.
     */
    public static List<FlowTrail> trails() {
        return TRAILS;
    }

    static void addTrail(FlowTrail trail) {
        TRAILS.add(trail);
    }

    private static ParticleEmitter create(double turbulence, boolean speedColor) {
        ParticleSystemManager manager = VeilRenderSystem.renderer().getParticleManager();
        ParticleEmitter emitter = manager.createEmitter(EMITTER);
        if (emitter == null) {
            return null;
        }
        FlowTracer.Settings settings = FlowTracer.Settings.DEFAULT;
        emitter.addModule(new GasFlowModuleData(settings.response(), turbulence, settings.turbulenceTime(), settings.fadeTicks(), true, speedColor));
        emitter.setCount(0);
        manager.addParticleSystem(emitter);
        return emitter;
    }

    private static void removeView() {
        for (ParticleEmitter emitter : VIEW) {
            emitter.remove();
        }
        VIEW.clear();
    }

    private static void clear() {
        removeView();
        for (Source source : BLOCKS.values()) {
            source.emitter.remove();
        }
        BLOCKS.clear();
        TRAILS.clear();
        emptySince = -1;
        FIELD.clear();
        seeding = false;
    }

    private static double spread() {
        return (RANDOM.nextDouble() * 2 - 1) * BLOCK_SPREAD;
    }

    private static boolean isSolid(double x, double y, double z) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null) {
            return false;
        }
        BlockPos pos = BlockPos.containing(x, y, z);
        BlockState state = current.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(current, pos);
        if (shape.isEmpty()) {
            return false;
        }
        for (AABB box : shape.toAabbs()) {
            if (box.contains(x - pos.getX(), y - pos.getY(), z - pos.getZ())) {
                return true;
            }
        }
        return false;
    }

    private static final class Source {

        private final ParticleEmitter emitter;
        private final double turbulence;
        private final Vector3d face = new Vector3d();
        private int seen;
        private int interval = 1;

        private Source(ParticleEmitter emitter, double turbulence) {
            this.emitter = emitter;
            this.turbulence = turbulence;
        }
    }
}
