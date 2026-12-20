package xyz.volcanobay.empiric.api.network;

import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;

import java.util.HashSet;
import java.util.Set;

/**
 * The module of one network. The shape queries only answer on the server, and see the network as it is after the
 * last applied change.
 */
public abstract class NetworkModule extends Module<NetworkAttachment> {

    public final int id() {
        return attachment().id();
    }

    public final NetworkSpace<?> space() {
        return attachment().space();
    }

    public final Level level() {
        return attachment().level();
    }

    /**
     * How many octs the network holds.
     */
    public final long octCount() {
        return space().octCount(id());
    }

    /**
     * Whether the network's type counts it as open to the outside.
     */
    public final boolean isOpen() {
        return space().isOpen(id());
    }

    /**
     * Whether the network reaches a chunk that isn't loaded.
     */
    public final boolean touchesUnloaded() {
        return space().touchesUnloaded(id());
    }

    public final boolean contains(long x, long y, long z) {
        return space().componentAt(x, y, z) == id();
    }

    /**
     * Visits every fragment of the network, the members of one 4³-oct cell that connect inside it.
     */
    public final void forEachFragment(NetworkSpace.FragmentVisitor visitor) {
        space().forEachFragment(id(), visitor);
    }

    public final void forEachOct(NetworkSpace.OctVisitor visitor) {
        space().forEachOct(id(), visitor);
    }

    /**
     * Visits every face between a member and an oct outside the network, with that oct and the direction to it.
     */
    public final void forEachBoundary(RegionGraph.BoundaryVisitor visitor) {
        space().forEachBoundary(id(), visitor);
    }

    /**
     * A new set of every member oct. It costs memory per oct, so prefer {@link #forEachFragment} for large networks.
     */
    public final Set<SpatialPos> members() {
        Set<SpatialPos> members = new HashSet<>();
        forEachOct((x, y, z) -> members.add(new SpatialPos(x, y, z)));
        return members;
    }

    /**
     * Called after the network's shape changed, and once when its module is attached.
     */
    public void update() {
    }

    /**
     * Takes in the contents of a network whose octs this one took over. The absorbed module is detached after.
     */
    public void onMerged(NetworkModule absorbed) {
    }

    /**
     * Hands a share of the contents to a network that split off from this one.
     */
    public void onSplit(NetworkModule split) {
    }
}
