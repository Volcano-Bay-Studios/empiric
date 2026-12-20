package xyz.volcanobay.empiric.api.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.core.module.ModuleEvent;
import xyz.volcanobay.empiric.core.module.ModuleEventListener;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.network.ConnectRule;
import xyz.volcanobay.empiric.system.NetworkSystem;

import java.util.function.Supplier;

/**
 * A kind of spatial network, such as rooms of air or pipes. Every oct of the world gets a class from
 * {@link #classify(BlockState)}, where 0 means the oct isn't a member. Members that touch, and whose classes connect by
 * {@link #rule()}, form one network, which carries a module of type {@code N}.
 *
 * <p>The members of every loaded chunk are kept in a region graph while the type is enabled, so networks split and
 * merge exactly as blocks change. Changes are applied at the end of the tick, or earlier when something asks for a
 * network.
 */
public class NetworkType<N extends NetworkModule> {

    private final ResourceLocation id;
    private final ModuleType<N, NetworkAttachment> moduleType;
    private int index = -1;

    public NetworkType(ResourceLocation id, Class<N> moduleClass, Supplier<N> factory) {
        this.id = id;
        this.moduleType = ModuleType.builder(id::toString, moduleClass, EmpiricAttachments.NETWORK, factory).build();
    }

    public ResourceLocation id() {
        return id;
    }

    public ModuleType<N, NetworkAttachment> moduleType() {
        return moduleType;
    }

    public <E> void listen(String modId, ModuleEvent<E> event, ModuleEventListener<? super N, ? super E> listener) {
        moduleType.listen(modId, event, listener);
    }

    public boolean unlisten(String modId) {
        return moduleType.unlisten(modId);
    }

    public int index() {
        return index;
    }

    public void assignIndex(int index) {
        this.index = index;
    }

    public boolean isEnabled() {
        return moduleType.isEnabled();
    }

    public NetworkSpace<N> get(Level level) {
        return NetworkSystem.space(level, this);
    }

    /**
     * The class of the octs of a block, from 1 to 255, or 0 when they aren't members. By default a {@link
     * SpatialNetworkable} block is class 1 if it lists this type, and any other block takes its class from the {@link
     * NetworkMember} type module in its prototype. Called once per distinct state of a section, so it must only depend
     * on the state.
     */
    public int classify(BlockState state) {
        if (state.getBlock() instanceof SpatialNetworkable networkable) {
            return networkable.spatialNetworks().contains(this) ? 1 : 0;
        }
        return NetworkMembers.classify(this, state);
    }

    /**
     * The class of one oct of a full oct block.
     */
    public int classifyOct(BlockState octState) {
        return classify(octState);
    }

    /**
     * Which classes join when their octs touch.
     */
    public ConnectRule rule() {
        return ConnectRule.ANY;
    }

    /**
     * A number that changes whenever {@link #classify} may give different classes than before, such as after a data
     * reload. Every loaded section is rebuilt when it changes. By default it changes when prototypes reload, since
     * they can make blocks members.
     */
    public int generation() {
        return NetworkMembers.generation();
    }

    /**
     * Whether a network is open to the outside, such as air under the sky. No network is open by default.
     */
    public boolean isOpen(NetworkSpace<N> space, int component) {
        return false;
    }

    @Override
    public String toString() {
        return id.toString();
    }
}
