package xyz.volcanobay.empiric.api.network;

import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * Network membership given by the {@link NetworkMember} type module of a block. {@link NetworkType#classify} uses it for
 * blocks that aren't {@link SpatialNetworkable}. Content blocks from datapacks share one block, so they can't be members
 * this way.
 */
public final class NetworkMembers {

    @Register("network_member")
    public static final HolderModuleType<NetworkMember, TypeAttachment, Object> MODULE = HolderModuleType.TYPE.builder(NetworkMember.class, NetworkMember::new).build();

    private NetworkMembers() {
    }

    /**
     * Changes whenever prototypes reload, for {@link NetworkType#generation}.
     */
    public static int generation() {
        return BlockTypes.generation();
    }

    /**
     * The block's class in the network type, or 0 if its type modules don't make it a member.
     */
    public static int classify(NetworkType<?> type, BlockState state) {
        NetworkMember member = MODULE.get(state);
        if (member == null || !member.networks.contains(type.id().toString())) {
            return 0;
        }
        return Math.clamp(member.memberClass, 1, 255);
    }
}
