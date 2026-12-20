package xyz.volcanobay.empiric.networking;

import xyz.volcanobay.empiric.networking.handler.EmpiricClientPacketHandler;
import xyz.volcanobay.empiric.networking.handler.EmpiricServerPacketHandler;
import xyz.volcanobay.empiric.networking.packet.*;
import xyz.volcanobay.empiric.platform.PacketRegistrar;

public class EmpiricMessages {

    public static void register(PacketRegistrar packets) {
        packets.serverbound(ModuleSyncC2SPacket.TYPE, ModuleSyncC2SPacket.CODEC, EmpiricServerPacketHandler::handleModuleSync);
        packets.clientbound(ModuleSyncS2CPacket.TYPE, ModuleSyncS2CPacket.CODEC, EmpiricClientPacketHandler::handleModuleSync);
        packets.clientbound(DebugSubscriptionsS2CPacket.TYPE, DebugSubscriptionsS2CPacket.CODEC, EmpiricClientPacketHandler::handleDebugSubscriptions);
        packets.clientbound(DataEntriesS2CPacket.TYPE, DataEntriesS2CPacket.CODEC, EmpiricClientPacketHandler::handleDataEntries);
        packets.clientbound(ModuleRemoveS2CPacket.TYPE, ModuleRemoveS2CPacket.CODEC, EmpiricClientPacketHandler::handleModuleRemove);
        packets.clientbound(ModuleClearS2CPacket.TYPE, ModuleClearS2CPacket.CODEC, EmpiricClientPacketHandler::handleModuleClear);
        packets.clientbound(TemperatureSectionS2CPacket.TYPE, TemperatureSectionS2CPacket.CODEC, EmpiricClientPacketHandler::handleTemperatureSection);
        packets.clientbound(EntityThingsS2CPacket.TYPE, EntityThingsS2CPacket.CODEC, EmpiricClientPacketHandler::handleEntityThings);
        packets.clientbound(OctBreakS2CPacket.TYPE, OctBreakS2CPacket.CODEC, EmpiricClientPacketHandler::handleOctBreak);
        packets.clientbound(NetworkOverlayS2CPacket.TYPE, NetworkOverlayS2CPacket.CODEC, EmpiricClientPacketHandler::handleNetworkOverlay);
        packets.clientbound(FlowOverlayS2CPacket.TYPE, FlowOverlayS2CPacket.CODEC, EmpiricClientPacketHandler::handleFlowOverlay);
        packets.clientbound(WindS2CPacket.TYPE, WindS2CPacket.CODEC, EmpiricClientPacketHandler::handleWind);
        packets.clientbound(FlowFieldS2CPacket.TYPE, FlowFieldS2CPacket.CODEC, EmpiricClientPacketHandler::handleFlowField);
        packets.serverbound(BlockCopyC2SPacket.TYPE, BlockCopyC2SPacket.CODEC, EmpiricServerPacketHandler::handleBlockCopy);
        packets.serverbound(UiOpenC2SPacket.TYPE, UiOpenC2SPacket.CODEC, EmpiricServerPacketHandler::handleUiOpen);
        packets.serverbound(ThingMoveC2SPacket.TYPE, ThingMoveC2SPacket.CODEC, EmpiricServerPacketHandler::handleThingMove);
        packets.serverbound(ControlPointerC2SPacket.TYPE, ControlPointerC2SPacket.CODEC, EmpiricServerPacketHandler::handleControlPointer);
        packets.serverbound(ThingUseC2SPacket.TYPE, ThingUseC2SPacket.CODEC, EmpiricServerPacketHandler::handleThingUse);
        packets.serverbound(ActionC2SPacket.TYPE, ActionC2SPacket.CODEC, EmpiricServerPacketHandler::handleAction);
        packets.serverbound(UiCloseC2SPacket.TYPE, UiCloseC2SPacket.CODEC, EmpiricServerPacketHandler::handleUiClosed);
        packets.serverbound(UiSlotC2SPacket.TYPE, UiSlotC2SPacket.CODEC, EmpiricServerPacketHandler::handleUiSlot);
        packets.serverbound(UiPointerC2SPacket.TYPE, UiPointerC2SPacket.CODEC, EmpiricServerPacketHandler::handleUiPointer);
        packets.clientbound(UiPointerS2CPacket.TYPE, UiPointerS2CPacket.CODEC, EmpiricClientPacketHandler::handleUiPointer);
        packets.clientbound(UiOpenS2CPacket.TYPE, UiOpenS2CPacket.CODEC, EmpiricClientPacketHandler::handleUiOpen);
        packets.clientbound(UiCloseS2CPacket.TYPE, UiCloseS2CPacket.CODEC, EmpiricClientPacketHandler::handleUiClose);
        packets.clientbound(UiSurfaceS2CPacket.TYPE, UiSurfaceS2CPacket.CODEC, EmpiricClientPacketHandler::handleUiSurface);
        packets.clientbound(InspectS2CPacket.TYPE, InspectS2CPacket.CODEC, EmpiricClientPacketHandler::handleInspect);
        packets.serverbound(InspectC2SPacket.TYPE, InspectC2SPacket.CODEC, EmpiricServerPacketHandler::handleInspect);
        packets.clientbound(StudioS2CPacket.TYPE, StudioS2CPacket.CODEC, EmpiricClientPacketHandler::handleStudio);
        packets.serverbound(StudioC2SPacket.TYPE, StudioC2SPacket.CODEC, EmpiricServerPacketHandler::handleStudio);
        packets.serverbound(StudioUploadC2SPacket.TYPE, StudioUploadC2SPacket.CODEC, EmpiricServerPacketHandler::handleStudioUpload);
        packets.clientbound(TemperatureOverlayS2CPacket.TYPE, TemperatureOverlayS2CPacket.CODEC, EmpiricClientPacketHandler::handleTemperatureOverlay);
        packets.clientbound(SoundStartS2CPacket.TYPE, SoundStartS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundStart);
        packets.clientbound(SoundInputS2CPacket.TYPE, SoundInputS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundInput);
        packets.clientbound(SoundStopS2CPacket.TYPE, SoundStopS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundStop);
        packets.clientbound(SoundEditorS2CPacket.TYPE, SoundEditorS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundEditor);
        packets.clientbound(SoundMusicS2CPacket.TYPE, SoundMusicS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundMusic);
        packets.clientbound(SoundDebugS2CPacket.TYPE, SoundDebugS2CPacket.CODEC, EmpiricClientPacketHandler::handleSoundDebug);
    }
}
