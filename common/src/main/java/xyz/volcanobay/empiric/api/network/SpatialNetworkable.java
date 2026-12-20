package xyz.volcanobay.empiric.api.network;

import java.util.List;

/**
 * A block or oct block whose octs are members of the listed network types, as class 1. Types that need more classes
 * override {@link NetworkType#classify}. Blocks made from data use a {@link NetworkMember} type module in their
 * prototype instead.
 */
public interface SpatialNetworkable {

    List<NetworkType<?>> spatialNetworks();
}
