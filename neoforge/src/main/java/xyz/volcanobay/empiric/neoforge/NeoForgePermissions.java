package xyz.volcanobay.empiric.neoforge;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.studio.StudioSystem;

/**
 * Empiric's permission nodes through NeoForge's permission API, so a permission mod can grant them. Without one, they
 * fall back to op level 2.
 */
final class NeoForgePermissions {

    private static final PermissionNode<Boolean> EDIT = new PermissionNode<>(Empiric.MODID, "edit", PermissionTypes.BOOLEAN,
            (player, id, context) -> player != null && player.hasPermissions(2));

    private NeoForgePermissions() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((PermissionGatherEvent.Nodes event) -> event.addNodes(EDIT));
        Platform.permissions(NeoForgePermissions::check);
    }

    private static boolean check(ServerPlayer player, String node) {
        if (node.equals(StudioSystem.PERMISSION)) {
            return PermissionAPI.getPermission(player, EDIT);
        }
        return player.hasPermissions(2);
    }
}
