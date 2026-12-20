package xyz.volcanobay.empiric.registry;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.data.ItemModules;

import java.util.function.Supplier;

public final class EmpiricDataComponents {

    @Register("modules")
    private static final DataComponentType<ItemModules> MODULES_TYPE = DataComponentType.<ItemModules>builder()
            .persistent(ItemModules.CODEC)
            .networkSynchronized(ItemModules.STREAM_CODEC)
            .build();

    @Register("block_modules")
    private static final DataComponentType<ItemModules> BLOCK_MODULES_TYPE = DataComponentType.<ItemModules>builder()
            .persistent(ItemModules.CODEC)
            .networkSynchronized(ItemModules.STREAM_CODEC)
            .build();

    @Register("content")
    private static final DataComponentType<String> CONTENT_TYPE = DataComponentType.<String>builder()
            .persistent(Codec.STRING)
            .networkSynchronized(ByteBufCodecs.STRING_UTF8)
            .build();

    @Register("thing")
    private static final DataComponentType<CompoundTag> THING_TYPE = DataComponentType.<CompoundTag>builder()
            .persistent(CompoundTag.CODEC)
            .networkSynchronized(ByteBufCodecs.COMPOUND_TAG)
            .build();

    public static final Supplier<DataComponentType<ItemModules>> MODULES = () -> MODULES_TYPE;

    /**
     * The content id of an old content block's item, which is converted to the item of that id when it loads.
     */
    public static final Supplier<DataComponentType<String>> CONTENT = () -> CONTENT_TYPE;

    /**
     * The saved modules of a copied block, restored when the item places it.
     */
    public static final Supplier<DataComponentType<ItemModules>> BLOCK_MODULES = () -> BLOCK_MODULES_TYPE;

    /**
     * The saved state of a thing packed into an item, which is its modules and children. See
     * {@link xyz.volcanobay.empiric.api.thing.Things#pack}.
     */
    public static final Supplier<DataComponentType<CompoundTag>> THING = () -> THING_TYPE;

    private EmpiricDataComponents() {
    }
}
