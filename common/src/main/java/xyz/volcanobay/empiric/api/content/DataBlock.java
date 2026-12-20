package xyz.volcanobay.empiric.api.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import xyz.volcanobay.empiric.mixin.content.BlockBehaviourMutator;
import xyz.volcanobay.empiric.mixin.content.BlockMutator;
import xyz.volcanobay.empiric.mixin.content.BlockPropertiesAccessor;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.ui.UiScreenType;
import xyz.volcanobay.empiric.api.ui.UiScreens;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.event.BlockEvents;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.module.BonemealRule;
import xyz.volcanobay.empiric.api.block.module.CloneRule;
import xyz.volcanobay.empiric.api.block.module.ContainerModule;
import xyz.volcanobay.empiric.api.block.module.FallRule;
import xyz.volcanobay.empiric.api.block.module.LiquidRule;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * A block registered from a prototype, with its prototype's modules. It is built from its {@link DataSettings}, and a
 * changed prototype rebuilds it. Every vanilla hook first asks the block's {@link BlockHooks} type modules, then raises
 * a {@link BlockEvents} event on the server.
 *
 * <p>It always has {@link #LIT}, {@link #FACING} if the prototype sets {@code "facing": true}, and the properties of
 * its type modules. The block setting {@code "facing_mode"} picks the way facing is chosen on placement, one of
 * {@code clicked_face} (the default), {@code look}, {@code horizontal_look} and {@code horizontal_clicked}.
 * {@link #LIT} is an output, which a graph sets with a {@code block_property} node. The {@code screen} setting is the
 * default use, and it opens only when no action took the input.
 *
 * <p>A subclass that adds properties overrides {@link #createBlockStateDefinition} and calls super first.
 * {@link #settings(StateDefinition.Builder)} gives it the settings there, since fields aren't set yet.
 */
public class DataBlock extends Block implements SimpleWaterloggedBlock, Fallable, BonemealableBlock, WorldlyContainerHolder {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static final Property<?>[][] SIDES = {
            {BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.NORTH, BlockStateProperties.EAST},
            {BlockStateProperties.SOUTH_WALL, BlockStateProperties.WEST_WALL, BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL}
    };

    private static final ThreadLocal<DataSettings> BUILDING = new ThreadLocal<>();
    private static final ThreadLocal<TypeAttachment> BUILDING_TYPES = new ThreadLocal<>();

    private record Particles(SimpleParticleType type, int count, double chance, double speed) {
    }

    private DataSettings settings;
    private VoxelShape shape;
    private ResourceLocation screen;
    private List<Particles> particles;
    private TypeAttachment builtTypes;
    private boolean facing;
    private String facingMode;
    private boolean full;
    private boolean redstone;
    private boolean comparator;
    private boolean randomTicks;

    public DataBlock(DataSettings settings) {
        super(properties(settings));
        try {
            apply(settings);
        } finally {
            BUILDING.remove();
            BUILDING_TYPES.remove();
        }
    }

    private void apply(DataSettings settings) {
        this.builtTypes = BUILDING_TYPES.get() == null ? TypeAttachment.EMPTY : BUILDING_TYPES.get();
        this.settings = settings;
        this.facing = settings.bool(DataSettings.BLOCK, "facing", false);
        this.facingMode = settings.string(DataSettings.BLOCK, "facing_mode", "clicked_face");
        this.full = settings.fullBlock();
        this.shape = full ? Shapes.block() : settings.shape();
        String screenId = settings.string(DataSettings.BLOCK, "screen", null);
        this.screen = screenId == null ? null : ResourceLocation.parse(screenId);
        this.particles = readParticles(settings);
        this.redstone = settings.bool(DataSettings.BLOCK, "redstone", false);
        this.comparator = settings.bool(DataSettings.BLOCK, "comparator", false);
        this.randomTicks = settings.bool(DataSettings.BLOCK, "random_ticks", false);
        BlockState state = stateDefinition.any().setValue(LIT, true);
        if (facing) {
            state = state.setValue(FACING, Direction.UP);
        }
        for (BlockHooks hook : builtTypes.hooks(BlockHooks.class)) {
            state = hook.defaultState(state);
        }
        registerDefaultState(state);
    }

    /**
     * Rebuilds the block's properties, state properties and default state in place from changed settings while the game
     * runs. The caller renumbers block states and remaps placed blocks with the returned map. Each new state
     * keeps the values of the properties both definitions share.
     *
     * @return each old state mapped to its new state
     */
    public Map<BlockState, BlockState> rebuild(DataSettings changed) {
        List<BlockState> old = stateDefinition.getPossibleStates();
        try {
            Properties properties = properties(changed);
            BlockPropertiesAccessor read = (BlockPropertiesAccessor) properties;
            BlockBehaviourMutator write = (BlockBehaviourMutator) this;
            write.empiric$setProperties(properties);
            write.empiric$setHasCollision(read.empiric$hasCollision());
            write.empiric$setExplosionResistance(read.empiric$explosionResistance());
            write.empiric$setRandomlyTicking(read.empiric$randomlyTicking());
            write.empiric$setSoundType(read.empiric$soundType());
            write.empiric$setFriction(read.empiric$friction());
            write.empiric$setSpeedFactor(read.empiric$speedFactor());
            write.empiric$setJumpFactor(read.empiric$jumpFactor());
            write.empiric$setDynamicShape(read.empiric$dynamicShape());
            StateDefinition.Builder<Block, BlockState> builder = new StateDefinition.Builder<>(this);
            createBlockStateDefinition(builder);
            ((BlockMutator) this).empiric$setStateDefinition(builder.create(Block::defaultBlockState, BlockState::new));
            apply(changed);
        } finally {
            BUILDING.remove();
            BUILDING_TYPES.remove();
        }
        Map<BlockState, BlockState> remap = new IdentityHashMap<>();
        for (BlockState state : old) {
            BlockState mapped = defaultBlockState();
            for (Property<?> property : state.getProperties()) {
                mapped = copy(state, mapped, property);
            }
            remap.put(state, mapped);
        }
        return remap;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        if (!to.hasProperty(property)) {
            return to;
        }
        return to.setValue(property, from.getValue(property));
    }

    private static Properties properties(DataSettings settings) {
        BUILDING.set(settings);
        List<String> problems = new ArrayList<>();
        TypeAttachment types = TypeAttachment.read(JsonNodes.toNode(settings.modules()), problems);
        BUILDING_TYPES.set(types);
        int light = settings.light();
        float hardness = settings.hardness();
        Properties properties = Properties.of().mapColor(MapColor.STONE).sound(SoundType.STONE).strength(hardness)
                .lightLevel(state -> state.getValue(LIT) ? light : 0);
        if (!settings.fullBlock()) {
            properties.noOcclusion().dynamicShape();
        }
        if (!settings.collision()) {
            properties.noCollission();
        }
        if (settings.bool(DataSettings.BLOCK, "random_ticks", false)) {
            properties.randomTicks();
        }
        for (BlockHooks hook : types.hooks(BlockHooks.class)) {
            hook.properties(properties);
        }
        return properties;
    }

    /**
     * The settings of the block being built, for use inside {@link #createBlockStateDefinition}.
     */
    protected static DataSettings settings(StateDefinition.Builder<Block, BlockState> builder) {
        return BUILDING.get();
    }

    public DataSettings settings() {
        return settings;
    }

    /**
     * The type modules the block was registered with, which decided its state properties. {@link TypeAttachment#of}
     * gives the loaded prototype's.
     */
    public TypeAttachment builtTypes() {
        return builtTypes;
    }

    public boolean faces() {
        return facing;
    }

    /**
     * @return A new matrix from the block thing's pixels to the block's pixels for the state. It starts as the turn of
     * the {@code facing} property, if the block has one, and then each block type module gets to change it.
     */
    public Matrix4f thingFrame(BlockState state) {
        Matrix4f frame = facing && state.hasProperty(FACING) ? FacingFrames.frame(state.getValue(FACING)) : new Matrix4f();
        for (BlockHooks hook : hooks()) {
            frame = hook.thingFrame(state, frame);
        }
        return frame;
    }

    private List<BlockHooks> hooks() {
        if (stateDefinition == null) {
            return List.of();
        }
        return BlockTypes.hooks(this);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        Set<Property<?>> properties = new LinkedHashSet<>();
        properties.add(LIT);
        DataSettings building = settings(builder);
        if (building != null && building.bool(DataSettings.BLOCK, "facing", false)) {
            properties.add(FACING);
        }
        TypeAttachment types = BUILDING_TYPES.get();
        if (types != null) {
            for (BlockHooks hook : types.hooks(BlockHooks.class)) {
                properties.addAll(hook.stateProperties());
            }
        }
        builder.add(properties.toArray(new Property<?>[0]));
    }

    /**
     * The facing a placement gets for a {@code facing_mode}. An unknown mode is treated as {@code clicked_face}.
     */
    public static Direction placementFacing(String mode, BlockPlaceContext context) {
        return switch (mode) {
            case "look" -> context.getNearestLookingDirection().getOpposite();
            case "horizontal_look" -> context.getHorizontalDirection().getOpposite();
            case "horizontal_clicked" -> context.getClickedFace().getAxis().isHorizontal() ? context.getClickedFace() : context.getHorizontalDirection().getOpposite();
            default -> context.getClickedFace();
        };
    }

    /**
     * The position of the core of a multiblock the state belongs to, or {@code pos} for any other block.
     */
    public static BlockPos corePos(BlockState state, BlockPos pos) {
        if (!(state.getBlock() instanceof DataBlock block)) {
            return pos;
        }
        BlockPos core = pos;
        for (BlockHooks hook : block.hooks()) {
            core = hook.corePos(state, core);
        }
        return core;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        if (facing) {
            state = state.setValue(FACING, placementFacing(facingMode, context));
        }
        for (BlockHooks hook : hooks()) {
            state = hook.placement(state, context);
            if (state == null) {
                return null;
            }
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && !(state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
        }
        return state;
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        boolean replaceable = super.canBeReplaced(state, context);
        for (BlockHooks hook : hooks()) {
            replaceable = hook.canBeReplaced(state, context, replaceable);
        }
        return replaceable;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        for (BlockHooks hook : hooks()) {
            if (!hook.canSurvive(state, level, pos)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        scheduleWater(state, level, pos);
        BlockState updated = state;
        for (BlockHooks hook : hooks()) {
            updated = hook.updateShape(updated, direction, neighbor, level, pos, neighborPos);
            if (updated.isAir()) {
                return updated;
            }
        }
        return updated;
    }

    public static void scheduleWater(BlockState state, LevelAccessor level, BlockPos pos) {
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState rotated = turn(state, rotation::rotate);
        for (BlockHooks hook : hooks()) {
            rotated = hook.rotate(rotated, rotation);
        }
        return rotated;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState mirrored = turn(state, mirror::mirror);
        for (BlockHooks hook : hooks()) {
            mirrored = hook.mirror(mirrored, mirror);
        }
        return mirrored;
    }

    private static BlockState turn(BlockState state, UnaryOperator<Direction> turn) {
        BlockState turned = state;
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty direction) {
                turned = turned.setValue(direction, turn.apply(state.getValue(direction)));
            }
        }
        for (Property<?>[] sides : SIDES) {
            if (!state.hasProperty(sides[0])) {
                continue;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                turned = copy(turned, sides[turn.apply(direction).get2DDataValue()], state.getValue(sides[direction.get2DDataValue()]));
            }
        }
        return turned;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState copy(BlockState state, Property<?> property, Comparable<?> value) {
        return state.setValue((Property<T>) property, (T) value);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = baseShape();
        for (BlockHooks hook : hooks()) {
            shape = hook.shape(state, level, pos, context, shape);
        }
        return shape;
    }

    private VoxelShape baseShape() {
        return shape;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = super.getCollisionShape(state, level, pos, context);
        for (BlockHooks hook : hooks()) {
            shape = hook.collisionShape(state, level, pos, context, shape);
        }
        return shape;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        boolean use = super.useShapeForLightOcclusion(state);
        for (BlockHooks hook : hooks()) {
            use = hook.useShapeForLightOcclusion(state, use);
        }
        return use;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        boolean propagates = super.propagatesSkylightDown(state, level, pos);
        for (BlockHooks hook : hooks()) {
            propagates = hook.propagatesSkylightDown(state, level, pos, propagates);
        }
        return propagates;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        FluidState fluid = super.getFluidState(state);
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            fluid = Fluids.WATER.getSource(false);
        }
        for (BlockHooks hook : hooks()) {
            fluid = hook.fluidState(state, fluid);
        }
        return fluid;
    }

    @Override
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            return false;
        }
        for (BlockHooks hook : hooks()) {
            if (hook instanceof LiquidRule rule && !rule.allowsLiquid(state)) {
                return false;
            }
        }
        return SimpleWaterloggedBlock.super.canPlaceLiquid(player, level, pos, state, fluid);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluidState) {
        if (!canPlaceLiquid(null, level, pos, state, fluidState.getType())) {
            return false;
        }
        return SimpleWaterloggedBlock.super.placeLiquid(level, pos, state, fluidState);
    }

    @Override
    public ItemStack pickupBlock(@Nullable Player player, LevelAccessor level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            return ItemStack.EMPTY;
        }
        return SimpleWaterloggedBlock.super.pickupBlock(player, level, pos, state);
    }

    /**
     * The items of the block if it has the container type module, so hoppers can use it, or null.
     */
    @Nullable
    @Override
    public WorldlyContainer getContainer(BlockState state, LevelAccessor level, BlockPos pos) {
        return level instanceof Level real ? ContainerModule.view(real, pos) : null;
    }

    @Override
    public void onLand(Level level, BlockPos pos, BlockState state, BlockState replaceableState, FallingBlockEntity fallingBlock) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof FallRule rule) {
                rule.onLand(level, pos, state, replaceableState, fallingBlock);
            }
        }
    }

    @Override
    public void onBrokenAfterFall(Level level, BlockPos pos, FallingBlockEntity fallingBlock) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof FallRule rule) {
                rule.onBrokenAfterFall(level, pos, fallingBlock);
            }
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof BonemealRule rule && rule.isBonemealTarget(state, level, pos)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof BonemealRule rule && rule.isBonemealTarget(state, level, pos)) {
                return rule.isBonemealSuccess(state, level, random, pos);
            }
        }
        return false;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof BonemealRule rule && rule.isBonemealTarget(state, level, pos)) {
                rule.performBonemeal(state, level, random, pos);
                return;
            }
        }
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        for (BlockHooks hook : hooks()) {
            if (hook instanceof CloneRule rule) {
                ItemStack stack = rule.cloneItem(state, level, pos);
                if (stack != null) {
                    return stack;
                }
            }
        }
        return super.getCloneItemStack(level, pos, state);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        boolean pathfindable = super.isPathfindable(state, type);
        for (BlockHooks hook : hooks()) {
            pathfindable = hook.isPathfindable(state, type, pathfindable);
        }
        return pathfindable;
    }

    /**
     * Drops what its loot table says, or itself if it has none, then what its type modules make of that.
     */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (drops.isEmpty() && asItem() != Items.AIR) {
            drops = List.of(new ItemStack(this));
        }
        for (BlockHooks hook : hooks()) {
            drops = hook.drops(state, drops);
        }
        return drops;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        for (BlockHooks hook : hooks()) {
            ItemInteractionResult result = hook.useItemOn(stack, state, level, pos, player, hand, hit);
            if (result != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
                return result;
            }
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        for (BlockHooks hook : hooks()) {
            InteractionResult result = hook.use(state, level, pos, player, hitResult);
            if (result != InteractionResult.PASS) {
                return result;
            }
        }
        if (screen == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        return player instanceof ServerPlayer serverPlayer && openScreen(serverPlayer, (ServerLevel) level, pos, screen) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean openScreen(ServerPlayer player, ServerLevel level, BlockPos pos, ResourceLocation id) {
        UiScreenType screen = UiScreens.get(id);
        if (screen == null || !screen.moduleType().isEnabled() || screen.moduleType().attachmentType() != EmpiricAttachments.BLOCK) {
            return false;
        }
        BlockAttachment attachment = BlockAttachment.get(level, pos);
        Module module = screen.moduleType().get(attachment);
        if (module == null) {
            module = screen.moduleType().attach(attachment);
        }
        return module != null && screen.open(player, module);
    }

    private static List<Particles> readParticles(DataSettings settings) {
        JsonObject block = settings.section(DataSettings.BLOCK);
        JsonElement value = block == null ? null : block.get("particles");
        if (value == null || !value.isJsonArray()) {
            return List.of();
        }
        List<Particles> found = new ArrayList<>();
        for (JsonElement element : value.getAsJsonArray()) {
            JsonObject object = element.getAsJsonObject();
            String id = GsonHelper.getAsString(object, "type");
            if (!(BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.parse(id)) instanceof SimpleParticleType type)) {
                Empiric.LOGGER.warn("{} has no simple particle type {}", settings.id(), id);
                continue;
            }
            found.add(new Particles(type, Math.clamp(GsonHelper.getAsInt(object, "count", 1), 0, 64), Math.clamp(GsonHelper.getAsDouble(object, "chance", 1), 0, 1), GsonHelper.getAsDouble(object, "speed", 0.02)));
        }
        return List.copyOf(found);
    }

    private void emitParticles(Level level, BlockPos pos, RandomSource random) {
        double top = pos.getY() + (shape.isEmpty() ? 1 : shape.max(Direction.Axis.Y)) + 0.02;
        for (Particles each : particles) {
            if (random.nextDouble() >= each.chance()) {
                continue;
            }
            for (int i = 0; i < each.count(); i++) {
                double x = pos.getX() + 0.2 + random.nextDouble() * 0.6;
                double z = pos.getZ() + 0.2 + random.nextDouble() * 0.6;
                level.addParticle(each.type(), x, top, z, 0, each.speed(), 0);
            }
        }
    }

    @Nullable
    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        for (BlockHooks hook : hooks()) {
            MenuProvider provider = hook.menuProvider(state, level, pos);
            if (provider != null) {
                return provider;
            }
        }
        return super.getMenuProvider(state, level, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) {
            emitParticles(level, pos, random);
        }
        for (BlockHooks hook : hooks()) {
            hook.animateTick(state, level, pos, random);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        for (BlockHooks hook : hooks()) {
            hook.onPlace(state, level, pos, oldState, movedByPiston);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.Placed(server, pos, state, oldState, movedByPiston));
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        for (BlockHooks hook : hooks()) {
            hook.placedBy(level, pos, state, placer, stack);
        }
        if (level instanceof ServerLevel server && placer != null) {
            EmpiricEvents.raise(level, pos, new BlockEvents.PlacedBy(server, pos, state, placer, stack));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        for (BlockHooks hook : hooks()) {
            hook.onRemove(state, level, pos, newState, movedByPiston);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.Removed(server, pos, state, newState, movedByPiston));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockState broken = state;
        for (BlockHooks hook : hooks()) {
            broken = hook.playerWillDestroy(level, pos, broken, player);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.Breaking(server, pos, state, player));
        }
        return super.playerWillDestroy(level, pos, broken, player);
    }

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        super.attack(state, level, pos, player);
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.Attacked(server, pos, state, player));
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        for (BlockHooks hook : hooks()) {
            hook.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.NeighborChanged(server, pos, state, neighbor, neighborPos, movedByPiston));
        }
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        boolean ticks = randomTicks;
        for (BlockHooks hook : hooks()) {
            ticks = hook.randomTicks(state, ticks);
        }
        return ticks;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        for (BlockHooks hook : hooks()) {
            hook.tick(state, level, pos, random);
        }
        EmpiricEvents.raise(level, pos, new BlockEvents.Ticked(level, pos, state, random, false));
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        for (BlockHooks hook : hooks()) {
            hook.randomTick(state, level, pos, random);
        }
        EmpiricEvents.raise(level, pos, new BlockEvents.Ticked(level, pos, state, random, true));
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        for (BlockHooks hook : hooks()) {
            hook.entityInside(state, level, pos, entity);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.EntityInside(server, pos, state, entity));
        }
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        for (BlockHooks hook : hooks()) {
            hook.stepOn(level, pos, state, entity);
        }
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, pos, new BlockEvents.SteppedOn(server, pos, state, entity));
        }
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
        if (level instanceof ServerLevel server) {
            if (EmpiricEvents.raise(level, pos, new BlockEvents.FellOn(server, pos, state, entity, fallDistance)).isCancelled()) {
                return;
            }
        }
        float multiplier = 1.0f;
        for (BlockHooks hook : hooks()) {
            multiplier = hook.fallDamage(level, state, pos, entity, fallDistance, multiplier);
        }
        if (multiplier == 1.0f) {
            super.fallOn(level, state, pos, entity, fallDistance);
        } else if (multiplier > 0) {
            entity.causeFallDamage(fallDistance, multiplier, level.damageSources().fall());
        }
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel server) {
            EmpiricEvents.raise(level, hit.getBlockPos(), new BlockEvents.ProjectileHit(server, hit.getBlockPos(), state, projectile, hit));
        }
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        boolean source = redstone;
        for (BlockHooks hook : hooks()) {
            source = hook.isSignalSource(state, source);
        }
        return source;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return signal(state, level, pos, direction, false);
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return signal(state, level, pos, direction, true);
    }

    private int signal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        int power = 0;
        for (BlockHooks hook : hooks()) {
            power = hook.signal(state, level, pos, direction, direct, power);
        }
        if (!redstone || !(level instanceof ServerLevel server)) {
            return power;
        }
        BlockEvents.Signal event = new BlockEvents.Signal(server, pos, state, direction, direct);
        event.setPower(power);
        return EmpiricEvents.raise(server, pos, event).power();
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        boolean has = comparator;
        for (BlockHooks hook : hooks()) {
            has = hook.hasAnalogOutput(state, has);
        }
        return has;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        int output = 0;
        for (BlockHooks hook : hooks()) {
            output = hook.analogOutput(state, level, pos, output);
        }
        if (!comparator || !(level instanceof ServerLevel server)) {
            return output;
        }
        BlockEvents.Comparator event = new BlockEvents.Comparator(server, pos, state);
        event.setOutput(output);
        return EmpiricEvents.raise(server, pos, event).output();
    }
}
