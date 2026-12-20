package xyz.volcanobay.empiric.api.network;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes a block a member of spatial networks, as a type module, in place of {@link SpatialNetworkable}. Give it in a
 * prototype that covers the block, such as {@code "modules": {"empiric:network_member": {"networks": ["empiric:volume"]}}}.
 * It adds no state properties, so it works for any block a prototype lists, data blocks and vanilla ones alike. See
 * {@link NetworkMembers}.
 */
public class NetworkMember extends Module<TypeAttachment> {

    /**
     * The ids of the network types the block's octs belong to.
     */
    @Data
    public List<String> networks = new ArrayList<>();
    /**
     * The member class in those networks, from 1 to 255. Types whose rule tells classes apart, like pipe colours, use it.
     */
    @Data
    public int memberClass = 1;
}
