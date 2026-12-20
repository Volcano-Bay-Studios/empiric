package xyz.volcanobay.empiric.fabric;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.platform.Platform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Empiric's permission nodes through fabric-permissions-api when it is installed, so a permission mod can grant them.
 * Without it, they fall back to op level 2. The API is looked up once at startup, as it isn't a dependency.
 */
final class FabricPermissions {

    private static final String MOD = "fabric-permissions-api-v0";
    private static final String API = "me.lucko.fabric.api.permissions.v0.Permissions";

    private FabricPermissions() {
    }

    static void register() {
        if (!FabricLoader.getInstance().isModLoaded(MOD)) {
            return;
        }
        MethodHandle check;
        try {
            Class<?> permissions = Class.forName(API);
            check = MethodHandles.publicLookup().findStatic(permissions, "check", MethodType.methodType(boolean.class, Entity.class, String.class, int.class));
        } catch (ReflectiveOperationException e) {
            Empiric.LOGGER.warn("Couldn't use fabric-permissions-api, Empiric's permissions fall back to op level 2: {}", e.toString());
            return;
        }
        Platform.permissions((player, node) -> check(check, player, node));
    }

    private static boolean check(MethodHandle check, ServerPlayer player, String node) {
        try {
            return (boolean) check.invokeExact((Entity) player, node, 2);
        } catch (Throwable e) {
            return player.hasPermissions(2);
        }
    }
}
