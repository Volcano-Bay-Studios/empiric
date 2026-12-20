package xyz.volcanobay.empiric.api.thing;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.attachment.WorldAttachment;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartStacking;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.module.ModuleHolder;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.ThingSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * One placed or carried object with an identity that stays the same for its whole life. Its modules are saved and
 * synced like those of a block or entity. A thing without modules or children stays cheap.
 * <p>
 * The methods that set links, the root, the live flag and the pending module bytes are for {@link Things} and
 * {@link ThingSystem}. Mods don't call them.
 */
public final class Thing implements WorldAttachment {

    private final UUID id;
    private final PartType type;
    private int count = 1;
    private ItemStack stack;
    private @Nullable Thing parent;
    private @Nullable String slot;
    private Pose pose = Pose.IDENTITY;
    private @Nullable List<Thing> children;
    private @Nullable ModuleHolder modules;
    private @Nullable ThingRoot root;
    private @Nullable byte[] pending;
    private boolean live;
    private @Nullable Map<String, UUID> docks;
    private @Nullable UUID dockMount;
    private @Nullable String dockPort;

    public Thing(UUID id, PartType type, ItemStack stack) {
        this.id = id;
        this.type = type;
        this.stack = stack;
    }

    public UUID id() {
        return id;
    }

    public PartType type() {
        return type;
    }

    public int count() {
        return count;
    }

    /**
     * @return Pixels tall its box is with its count, see {@link PartStacking#height}
     */
    public int boxHeight() {
        return PartStacking.height(type, count);
    }

    /**
     * Sets how many identical things this one stands for, and saves the root it is in.
     */
    public void setCount(int count) {
        if (this.count == count) {
            return;
        }
        this.count = count;
        ThingRoot root = root();
        if (root != null && side() == Side.SERVER) {
            root.changed();
        }
    }

    void restoreCount(int count) {
        this.count = count;
    }

    public ItemStack stack() {
        return stack;
    }

    public void setStack(ItemStack stack) {
        this.stack = stack;
    }

    public @Nullable Thing parent() {
        return parent;
    }

    public @Nullable String slot() {
        return slot;
    }

    public Pose pose() {
        return pose;
    }

    /**
     * @return The things in its slots, which can't be changed through the list
     */
    public List<Thing> children() {
        return children == null ? Collections.emptyList() : Collections.unmodifiableList(children);
    }

    /**
     * @return The things in the named slot, in the order they were put in
     */
    public List<Thing> children(String slot) {
        if (children == null) {
            return Collections.emptyList();
        }
        List<Thing> found = new ArrayList<>();
        for (Thing child : children) {
            if (slot.equals(child.slot)) {
                found.add(child);
            }
        }
        return found;
    }

    /**
     * @return The parent's description of the slot it is in, or null if it has no parent or the slot isn't described
     */
    public @Nullable SlotSpec slotSpec() {
        if (parent == null || slot == null) {
            return null;
        }
        return ThingSlots.get(parent.type, slot);
    }

    /**
     * @return A new matrix from its own pixels to its parent's, or to its slot's frame turned by its pose if the slot
     * isn't described
     */
    public Matrix4f toParent() {
        return slotFrame(slotSpec(), pose, type);
    }

    /**
     * @return A new matrix from the pixels of a thing at the pose in the slot to the parent's pixels, or from the pose
     * to the slot's frame if the slot isn't described
     */
    public static Matrix4f slotFrame(@Nullable SlotSpec spec, Pose pose) {
        Matrix4f matrix = new Matrix4f();
        if (spec != null) {
            matrix.translate(spec.x, spec.y, spec.z);
            if (spec.kind == SlotKind.SOCKET) {
                Frames.rotate(matrix, spec.yaw, spec.pitch, spec.roll);
            }
        }
        return matrix.mul(pose.matrix());
    }

    /**
     * Like {@link #slotFrame(SlotSpec, Pose)}, but a child of the type that a socket matches by an attachment is placed
     * so the attachment's frame lands on the socket's frame, see {@link ThingAttachments#matching}.
     *
     * @return A new matrix from the pixels of a thing of the type at the pose in the slot to the parent's pixels
     */
    public static Matrix4f slotFrame(@Nullable SlotSpec spec, Pose pose, PartType child) {
        Matrix4f matrix = slotFrame(spec, pose);
        PointSpec point = spec == null ? null : ThingAttachments.matching(spec, child);
        if (point != null) {
            matrix.mul(new Matrix4f(ThingAttachments.frame(point)).invert());
        }
        return matrix;
    }

    /**
     * @return A new matrix from its own pixels to the pixels of the block its tree is in, or its pixels in the top
     * thing's frame if the tree isn't in the world
     */
    public Matrix4f toRootPixels() {
        Matrix4f matrix = new Matrix4f();
        Thing node = this;
        while (node.parent != null) {
            matrix.mulLocal(node.toParent());
            node = node.parent;
        }
        if (node.root != null) {
            matrix.mulLocal(node.root.toBlockMatrix(node));
        }
        return matrix;
    }

    /**
     * @return The thing at the top of the tree it is in, which is itself if it has no parent
     */
    public Thing top() {
        Thing top = this;
        while (top.parent != null) {
            top = top.parent;
        }
        return top;
    }

    /**
     * @return Where the tree it is in lives, or null if the tree is not in the world
     */
    public @Nullable ThingRoot root() {
        return top().root;
    }

    /**
     * @return Whether it is in the world, which means it can be found by its id
     */
    public boolean isLive() {
        return live;
    }

    public boolean hasModules() {
        return modules != null && !modules.isEmpty();
    }

    /**
     * @return Its modules, which are created empty on the first call
     */
    @Override
    public ModuleHolder modules() {
        if (modules == null) {
            modules = new ModuleHolder(this);
        }
        return modules;
    }

    @Override
    public AttachmentType<?, ?> attachmentType() {
        return EmpiricAttachments.THING;
    }

    @Override
    public @Nullable Level level() {
        ThingRoot root = root();
        return root == null ? null : root.level();
    }

    @Override
    public @Nullable Collection<ServerPlayer> viewers() {
        ThingRoot root = root();
        return root == null ? null : root.viewers();
    }

    @Override
    public @Nullable Vec3 position() {
        ThingRoot root = root();
        return root == null ? null : Vec3.atCenterOf(root.anchor());
    }

    /**
     * Sets the pose of a top thing in its root. A child gets its pose from {@link #link}.
     */
    public void setPose(Pose pose) {
        this.pose = pose;
    }

    public void setRoot(@Nullable ThingRoot root) {
        this.root = root;
    }

    public void setLive(boolean live) {
        this.live = live;
    }

    @Nullable Map<String, UUID> docks() {
        return docks;
    }

    Map<String, UUID> docksOrCreate() {
        if (docks == null) {
            docks = new LinkedHashMap<>();
        }
        return docks;
    }

    @Nullable UUID dockMount() {
        return dockMount;
    }

    @Nullable String dockPort() {
        return dockPort;
    }

    void setDockedTo(@Nullable UUID mount, @Nullable String port) {
        this.dockMount = mount;
        this.dockPort = port;
    }

    public @Nullable byte[] pending() {
        return pending;
    }

    public void setPending(@Nullable byte[] pending) {
        this.pending = pending;
    }

    /**
     * Puts it in a slot of the parent, after the things already there.
     */
    public void link(Thing parent, @Nullable String slot, Pose pose) {
        unlink();
        this.parent = parent;
        this.slot = slot;
        this.pose = pose;
        if (parent.children == null) {
            parent.children = new ArrayList<>();
        }
        parent.children.add(this);
    }

    /**
     * Takes it out of its parent, which makes it the top of its own tree.
     */
    public void unlink() {
        if (parent == null) {
            return;
        }
        if (parent.children != null) {
            parent.children.remove(this);
            if (parent.children.isEmpty()) {
                parent.children = null;
            }
        }
        parent = null;
        slot = null;
        pose = Pose.IDENTITY;
    }

    @Override
    public String toString() {
        return "Thing[" + type.id() + " " + id + "]";
    }

    public static final class Type extends AttachmentType<Thing, UUID> {

        public Type() {
            super("empiric:thing");
        }

        @Override
        public Thing get(UUID key) {
            return find(key);
        }

        @Override
        public Thing find(UUID key) {
            return ThingSystem.find(WorldModuleSystem.server() != null ? Side.SERVER : Side.CLIENT, key);
        }

        @Override
        public void writeKey(DataBuffer buffer, Thing attachment, DataContext context) {
            buffer.putLong(attachment.id.getMostSignificantBits());
            buffer.putLong(attachment.id.getLeastSignificantBits());
        }

        @Override
        public Thing readKey(DataBuffer buffer, Side side, DataContext context) {
            UUID id = new UUID(buffer.takeLong(), buffer.takeLong());
            return ThingSystem.find(side, id);
        }

        @Override
        public void forEachLoaded(Side side, Consumer<Thing> action) {
            for (Thing thing : ThingSystem.loaded(side)) {
                if (thing.hasModules()) {
                    action.accept(thing);
                }
            }
        }
    }
}
