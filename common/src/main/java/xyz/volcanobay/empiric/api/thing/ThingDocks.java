package xyz.volcanobay.empiric.api.thing;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Links between things that each keep their own root, such as a canister block standing on a floor mount block. A port
 * of the mount records the thing docked at it, and the docked thing records where it is docked. The links are saved and
 * synced with the things.
 * <p>
 * These helpers only record what they are told. They never decide when something docks. The one thing they do on their
 * own is undock a thing when it is packed or destroyed. Moving a thing does not undock it.
 * <p>
 * A docked id may name a thing that isn't loaded, so check {@link #dockedThing} for null before using it.
 */
public final class ThingDocks {

    /**
     * Where a thing is docked.
     */
    public record Link(UUID mount, String port) {
    }

    private ThingDocks() {
    }

    /**
     * Docks {@code other} at a port of {@code mount}. Both must be live on the server in the same level, the mount's
     * type must have the port and it must be free, and {@code other} must not be docked anywhere.
     *
     * @return Whether the link was made
     */
    public static boolean dock(Thing mount, String port, Thing other) {
        if (mount == other || !mount.isLive() || !other.isLive() || mount.side() != Side.SERVER || other.side() != Side.SERVER) {
            return false;
        }
        if (mount.level() == null || mount.level() != other.level() || ThingPorts.get(mount.type(), port) == null) {
            return false;
        }
        if (docked(mount, port) != null || other.dockMount() != null) {
            return false;
        }
        mount.docksOrCreate().put(port, other.id());
        other.setDockedTo(mount.id(), port);
        announce(mount, other.id(), other, port, true);
        return true;
    }

    /**
     * Removes the link at a port of the mount.
     *
     * @return Whether there was one
     */
    public static boolean undock(Thing mount, String port) {
        UUID id = docked(mount, port);
        if (id == null || mount.side() != Side.SERVER) {
            return false;
        }
        mount.docks().remove(port);
        Thing other = ThingSystem.find(mount.side(), id);
        if (other != null && mount.id().equals(other.dockMount())) {
            other.setDockedTo(null, null);
        }
        announce(mount, id, other, port, false);
        return true;
    }

    /**
     * @return The id of the thing docked at the port, which may not be loaded, or null if the port is free
     */
    public static @Nullable UUID docked(Thing mount, String port) {
        Map<String, UUID> docks = mount.docks();
        return docks == null ? null : docks.get(port);
    }

    /**
     * @return The thing docked at the port, or null if the port is free or the thing isn't loaded
     */
    public static @Nullable Thing dockedThing(Thing mount, String port) {
        UUID id = docked(mount, port);
        return id == null ? null : ThingSystem.find(mount.side(), id);
    }

    /**
     * @return Where the thing is docked, or null if it isn't
     */
    public static @Nullable Link dockedTo(Thing other) {
        UUID mount = other.dockMount();
        String port = other.dockPort();
        return mount == null || port == null ? null : new Link(mount, port);
    }

    /**
     * Removes every link of the thing and of its descendants, in both directions. Packing and destroying call this, so
     * mods don't need to.
     */
    public static void undockAll(Thing top) {
        if (top.side() != Side.SERVER) {
            return;
        }
        List<Thing> things = new ArrayList<>();
        collect(top, things);
        for (Thing thing : things) {
            Map<String, UUID> docks = thing.docks();
            if (docks != null) {
                for (String port : new ArrayList<>(docks.keySet())) {
                    undock(thing, port);
                }
            }
            Link link = dockedTo(thing);
            if (link == null) {
                continue;
            }
            Thing mount = ThingSystem.find(thing.side(), link.mount());
            if (mount == null) {
                thing.setDockedTo(null, null);
            } else {
                undock(mount, link.port());
            }
        }
    }

    private static void collect(Thing thing, List<Thing> things) {
        things.add(thing);
        for (Thing child : thing.children()) {
            collect(child, things);
        }
    }

    private static void announce(Thing mount, UUID otherId, @Nullable Thing other, String port, boolean docked) {
        if (mount.hasModules()) {
            EmpiricEvents.raise(mount, new ThingEvents.DockChanged(mount, port, otherId, docked, true));
        }
        if (other != null && other.hasModules()) {
            EmpiricEvents.raise(other, new ThingEvents.DockChanged(other, port, mount.id(), docked, false));
        }
        changed(mount);
        if (other != null) {
            changed(other);
        }
    }

    private static void changed(Thing thing) {
        ThingRoot root = thing.root();
        if (root != null) {
            root.changed();
        }
    }
}
