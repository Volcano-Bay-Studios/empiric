package xyz.volcanobay.empiric.networking.handler;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.behavior.NetworkBehavior;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingControls;
import xyz.volcanobay.empiric.api.thing.ThingMoves;
import xyz.volcanobay.empiric.api.thing.ThingUse;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.spec.ObjectSpec;
import xyz.volcanobay.empiric.core.module.*;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.data.EmpiricBuffers;
import xyz.volcanobay.empiric.networking.packet.*;
import xyz.volcanobay.empiric.studio.StudioSystem;
import xyz.volcanobay.empiric.system.BlockModuleSystem;
import xyz.volcanobay.empiric.system.InspectorSystem;
import xyz.volcanobay.empiric.system.TrackingSystem;
import xyz.volcanobay.empiric.system.UiSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.BitSet;

public class EmpiricServerPacketHandler {

    public static void handleModuleSync(ModuleSyncC2SPacket packet, ServerPlayer player) {
        apply(player, packet);
    }

    public static void handleBlockCopy(BlockCopyC2SPacket packet, ServerPlayer player) {
        BlockModuleSystem.pick(player, packet.pos(), packet.selected());
    }

    public static void handleUiOpen(UiOpenC2SPacket packet, ServerPlayer player) {
        UiSystem.handleOpen(player, packet);
    }

    public static void handleThingMove(ThingMoveC2SPacket packet, ServerPlayer player) {
        if (!player.isSpectator()) {
            ThingMoves.handle(player, packet.move());
        }
    }

    public static void handleControlPointer(ControlPointerC2SPacket packet, ServerPlayer player) {
        if (!player.isSpectator()) {
            ThingControls.handle(player, packet.pointer());
        }
    }

    public static void handleAction(ActionC2SPacket packet, ServerPlayer player) {
        if (player.isSpectator()) {
            return;
        }
        Thing thing = Things.find(player.level(), packet.thing());
        if (thing != null) {
            Actions.run(player, thing, packet.action());
        }
    }

    public static void handleThingUse(ThingUseC2SPacket packet, ServerPlayer player) {
        InteractionHand[] hands = InteractionHand.values();
        if (packet.hand() < 0 || packet.hand() >= hands.length || player.isSpectator()) {
            return;
        }
        InteractionHand hand = hands[packet.hand()];
        ThingUse.use(player, hand, player.getItemInHand(hand));
    }

    public static void handleUiClosed(UiCloseC2SPacket packet, ServerPlayer player) {
        UiSystem.handleClosed(player, packet);
    }

    public static void handleInspect(InspectC2SPacket packet, ServerPlayer player) {
        InspectorSystem.handle(player, packet.json());
    }

    public static void handleStudio(StudioC2SPacket packet, ServerPlayer player) {
        StudioSystem.handle(player, packet.json());
    }

    public static void handleStudioUpload(StudioUploadC2SPacket packet, ServerPlayer player) {
        StudioSystem.upload(player, packet);
    }

    public static void handleUiSlot(UiSlotC2SPacket packet, ServerPlayer player) {
        UiSystem.slotClick(player, packet.data(), packet.slot(), packet.button());
    }

    public static void handleUiPointer(UiPointerC2SPacket packet, ServerPlayer player) {
        UiSystem.pointer(player, packet.data(), packet.x(), packet.y());
    }

    /**
     * Applies the client mutable fields the player may change. Fields it may not change are sent back with the server's
     * value, so the client doesn't keep showing an edit that never happened.
     */
    public static BitSet apply(ServerPlayer player, ModuleSyncC2SPacket packet) {
        return WorldModuleSystem.withLevel(player.serverLevel(), () -> read(player, packet));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BitSet read(ServerPlayer player, ModuleSyncC2SPacket packet) {
        ModuleSystem modules = EmpiricCore.modules();
        DataBuffer buffer = EmpiricBuffers.buffer(packet.data());
        DataContext context = modules.specs().context(Encoding.PACKED);
        try {
            Module<?> module = modules.readLocator(buffer, Side.SERVER, context);
            if (module == null) {
                return new BitSet();
            }
            NetworkBehavior network = module instanceof NetworkBehavior behavior ? behavior : null;
            ObjectSpec spec = module.spec();
            BitSet rejected = new BitSet();
            BitSet applied = spec.readFramed(buffer, module.data(), context, index -> {
                boolean accepted = spec.isClientMutable(index) && TrackingSystem.allows(module, index, player) && (network == null ? NetworkBehavior.inRange(module, player) : network.acceptClientUpdate(player, spec.synced()[index].id()));
                if (!accepted) {
                    rejected.set(index);
                }
                return accepted;
            });
            for (int index = applied.nextSetBit(0); index >= 0; index = applied.nextSetBit(index + 1)) {
                if (network != null) {
                    network.onClientUpdate(player, spec.synced()[index].id());
                }
                module.markDirty(spec.synced()[index].id());
            }
            if (!applied.isEmpty()) {
                modules.fire(module, ModuleEvents.SYNCED, new SyncedFields(spec, applied));
            }
            if (!rejected.isEmpty()) {
                Empiric.LOGGER.warn("Refused {} edit(s) to {} from {}", rejected.cardinality(), module.type().id(), player.getGameProfile().getName());
                PacketTarget sink = PacketTarget.player(player);
                for (ModuleSyncS2CPacket correction : ModuleSyncS2CPacket.dirty(module, rejected)) {
                    sink.trySend(correction);
                }
            }
            return applied;
        } catch (RuntimeException e) {
            Empiric.LOGGER.warn("Rejected a module update from {}: {}", player.getGameProfile().getName(), e.getMessage());
            return new BitSet();
        }
    }
}
