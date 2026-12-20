package xyz.volcanobay.empiric.platform;

import foundry.veil.Veil;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.platform.veil.VeilClientHooks;
import xyz.volcanobay.empiric.platform.veil.VeilPacketRegistrar;
import xyz.volcanobay.empiric.platform.veil.VeilRegistrar;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * The loader services Empiric uses. Registries, packets, client render hooks and the environment. Everything here uses
 * Veil for now, and this class and {@code platform.veil} are the only places that know it. Moving off Veil
 * means swapping these for loader code.
 */
public final class Platform {

    private Platform() {
    }

    private static final Map<String, Registrar<?>> REGISTRARS = new HashMap<>();
    private static Supplier<List<ModSource>> mods = List::of;
    private static BiPredicate<ServerPlayer, String> permissions = (player, node) -> player.hasPermissions(2);

    /**
     * A loaded mod and where its resources are.
     *
     * @param usesEmpiric whether it depends on empiric, which makes its content something empiric syncs
     * @param assets      its {@code assets} folder, or null
     * @param data        its {@code data} folder, or null
     * @param folders     whether it is loaded from folders rather than a jar, as the mods being developed are
     */
    public record ModSource(String id, String version, boolean usesEmpiric, Path assets, Path data, boolean folders) {
    }

    /**
     * Set by a loader that has a permission system. The check gets a player and a node such as {@code empiric.edit}, and
     * falls back to op level 2 when nothing else decides.
     */
    public static void permissions(BiPredicate<ServerPlayer, String> check) {
        permissions = check;
    }

    public static boolean hasPermission(ServerPlayer player, String node) {
        return permissions.test(player, node);
    }

    /**
     * Set by each loader while it initialises.
     */
    public static void mods(Supplier<List<ModSource>> supplier) {
        mods = supplier;
    }

    /**
     * Every loaded mod.
     */
    public static List<ModSource> mods() {
        return mods.get();
    }

    public static <T> Registrar<T> registrar(ResourceKey<? extends Registry<T>> registry) {
        return registrar(registry, Empiric.MODID);
    }

    @SuppressWarnings("unchecked")
    public static synchronized <T> Registrar<T> registrar(ResourceKey<? extends Registry<T>> registry, String namespace) {
        return (Registrar<T>) REGISTRARS.computeIfAbsent(registry.location() + "@" + namespace, name -> new VeilRegistrar<>(registry, namespace));
    }

    public static PacketRegistrar packets(String version) {
        return new VeilPacketRegistrar(Empiric.MODID, version);
    }

    /**
     * Hooks level rendering and the dev editors up to {@link xyz.volcanobay.empiric.EmpiricClient}.
     */
    public static void initClient() {
        VeilClientHooks.register();
    }

    public static boolean isDevelopment() {
        return Veil.platform().isDevelopmentEnvironment();
    }
}
