package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.InspectS2CPacket;

import java.util.*;

/**
 * Serves the module inspector. A player with permission level 2 looks at the modules on a block, block entity, entity,
 * chunk, level or the server, and edits their saved fields, attaches and detaches modules and applies prototypes. The
 * snapshot is sent again whenever it changes while the inspector is open.
 */
public final class InspectorSystem {

    private static final int REFRESH_TICKS = 10;
    private static final int MAX_MODULE_LENGTH = 64 * 1024;
    private static final Map<UUID, Viewing> VIEWING = new HashMap<>();
    private static int ticks;

    private InspectorSystem() {
    }

    /**
     * What the inspector looks at, as a node. It has a {@code kind} (block, block_entity, entity, chunk, level, server) plus
     * {@code x y z} or {@code entity}.
     */
    public static DataNode block(BlockPos pos, String kind) {
        DataNode target = DataNode.object();
        target.put("kind", DataNode.of(kind));
        target.put("x", DataNode.of((long) pos.getX()));
        target.put("y", DataNode.of((long) pos.getY()));
        target.put("z", DataNode.of((long) pos.getZ()));
        return target;
    }

    public static DataNode entity(Entity entity) {
        DataNode target = DataNode.object();
        target.put("kind", DataNode.of("entity"));
        target.put("entity", DataNode.of((long) entity.getId()));
        return target;
    }

    public static DataNode simple(String kind) {
        DataNode target = DataNode.object();
        target.put("kind", DataNode.of(kind));
        return target;
    }

    /**
     * Opens the inspector on the player's client.
     */
    public static void open(ServerPlayer player, DataNode target) {
        Viewing viewing = new Viewing(target, null);
        VIEWING.put(player.getUUID(), viewing);
        send(player, viewing, List.of());
    }

    public static void handle(ServerPlayer player, String json) {
        DataNode action = ToolSessions.parse(player, json);
        if (action == null) {
            return;
        }
        String kind = action.getString("action", "");
        if (kind.equals("close")) {
            VIEWING.remove(player.getUUID());
            return;
        }
        Viewing viewing = VIEWING.get(player.getUUID());
        if (viewing == null) {
            return;
        }
        if (kind.equals("open")) {
            viewing = new Viewing(action.get("target"), null);
            VIEWING.put(player.getUUID(), viewing);
            send(player, viewing, List.of());
            return;
        }
        send(player, viewing, perform(player.serverLevel(), viewing.target, action));
    }

    /**
     * Runs one inspector action (set, attach, detach or prototype) on the target without checking permissions, and
     * returns what went wrong.
     */
    public static List<String> perform(ServerLevel level, DataNode target, DataNode action) {
        List<String> problems = new ArrayList<>();
        try {
            act(level, target, action.getString("action", ""), action, problems);
        } catch (RuntimeException e) {
            problems.add(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        return problems;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void act(ServerLevel level, DataNode target, String kind, DataNode action, List<String> problems) {
        String moduleId = action.getString("module", "");
        ModuleType type = moduleId.isEmpty() ? null : EmpiricCore.modules().type(moduleId);
        switch (kind) {
            case "set" -> {
                Attachment attachment = resolve(level, target, false);
                Module<?> module = attachment == null || type == null ? null : (Module<?>) type.get(attachment);
                if (module == null) {
                    problems.add("No " + moduleId + " module here any more");
                    return;
                }
                Prototypes.readInto(module, action.get("values"), problems);
                module.markDirty();
            }
            case "detach" -> {
                Attachment attachment = resolve(level, target, false);
                if (attachment != null && type != null) {
                    type.detach(attachment);
                }
            }
            case "attach" -> {
                Attachment attachment = resolve(level, target, true);
                if (attachment == null || type == null) {
                    problems.add("Can't attach " + moduleId + " here");
                    return;
                }
                if (!type.isEnabled()) {
                    problems.add(moduleId + " isn't enabled");
                    return;
                }
                type.attach(attachment);
            }
            case "prototype" -> {
                Attachment attachment = resolve(level, target, true);
                String id = action.getString("id", "");
                int attached = attachment == null ? -1 : Prototypes.apply(attachment, id);
                if (attached < 0) {
                    problems.add("No prototype " + id);
                }
            }
            default -> {
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (VIEWING.isEmpty() || ++ticks % REFRESH_TICKS != 0) {
            return;
        }
        Iterator<Map.Entry<UUID, Viewing>> iterator = VIEWING.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Viewing> entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.hasPermissions(2)) {
                iterator.remove();
                continue;
            }
            send(player, entry.getValue(), null);
        }
    }

    /**
     * Sends the snapshot if it changed since the last one, or always when {@code problems} isn't null.
     */
    private static void send(ServerPlayer player, Viewing viewing, List<String> problems) {
        String json = ToolSessions.toJson(snapshot(player.serverLevel(), player, viewing.target), problems);
        if (problems == null && json.equals(viewing.last)) {
            return;
        }
        viewing.last = problems == null ? json : null;
        if (!ToolSessions.send(player, json, InspectS2CPacket.MAX_LENGTH, InspectS2CPacket::new)) {
            Empiric.LOGGER.warn("Inspector snapshot of {} is too large to send", viewing.target);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    /**
     * What the inspector shows for the target. It has {@code title}, {@code modules} (id to written fields), {@code addable},
     * {@code prototype}, {@code prototypes} and {@code related}.
     */
    public static DataNode snapshot(ServerLevel level, Entity viewer, DataNode target) {
        DataNode snapshot = DataNode.object();
        snapshot.put("target", target);
        Attachment attachment = resolve(level, target, false);
        snapshot.put("title", DataNode.of(title(level, target)));
        DataNode modules = DataNode.object();
        DataNode addable = DataNode.array();
        if (attachment != null) {
            DataContext context = EmpiricCore.specs().context(Encoding.KEYED);
            attachment.modules().forEach(module -> modules.put(module.type().id(), write(module, context)));
            DataEntry<Prototype> prototype = Prototypes.find(attachment);
            snapshot.put("prototype", DataNode.of(prototype == null ? "" : prototype.id()));
        }
        AttachmentType<?, ?> attachmentType = attachmentType(target.getString("kind", ""));
        if (attachmentType != null) {
            for (ModuleType<?, ?> type : EmpiricCore.modules().types()) {
                if (type.isEnabled() && type.attachmentType() == attachmentType && !modules.entries().containsKey(type.id())) {
                    addable.add(DataNode.of(type.id()));
                }
            }
        }
        snapshot.put("modules", modules);
        snapshot.put("addable", addable);
        DataNode prototypes = DataNode.array();
        for (DataEntry<Prototype> entry : Prototypes.TYPE.entries()) {
            prototypes.add(DataNode.of(entry.id()));
        }
        snapshot.put("prototypes", prototypes);
        snapshot.put("related", related(level, viewer, target));
        return snapshot;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DataNode write(Module<?> module, DataContext context) {
        try {
            DataNode node = ((ModuleType) module.type()).toNode(module, context);
            if (JsonNodes.toJson(node).toString().length() > MAX_MODULE_LENGTH) {
                DataNode stub = DataNode.object();
                stub.put("(too large to show)", DataNode.of(true));
                return stub;
            }
            return node;
        } catch (RuntimeException e) {
            DataNode stub = DataNode.object();
            stub.put("(can't be written)", DataNode.of(String.valueOf(e.getMessage())));
            return stub;
        }
    }

    private static DataNode related(ServerLevel level, Entity viewer, DataNode target) {
        DataNode list = DataNode.array();
        String kind = target.getString("kind", "");
        BlockPos pos = null;
        if (kind.equals("entity")) {
            Entity entity = level.getEntity((int) target.getNumber("entity", 0));
            if (entity != null) {
                pos = entity.blockPosition();
            }
        } else if (target.get("x") != null) {
            pos = new BlockPos((int) target.getNumber("x", 0), (int) target.getNumber("y", 0), (int) target.getNumber("z", 0));
        }
        if (pos != null) {
            list.add(labelled(block(pos, "block"), "Block"));
            if (level.getBlockEntity(pos) != null) {
                list.add(labelled(block(pos, "block_entity"), "Block entity"));
            }
            list.add(labelled(block(pos, "chunk"), "Chunk"));
        }
        if (viewer != null) {
            list.add(labelled(entity(viewer), "Yourself"));
        }
        list.add(labelled(simple("level"), "Level"));
        list.add(labelled(simple("server"), "Server"));
        return list;
    }

    private static DataNode labelled(DataNode target, String label) {
        DataNode entry = DataNode.object();
        entry.put("label", DataNode.of(label));
        entry.put("target", target);
        return entry;
    }

    private static String title(ServerLevel level, DataNode target) {
        String kind = target.getString("kind", "");
        return switch (kind) {
            case "entity" -> {
                Entity entity = level.getEntity((int) target.getNumber("entity", 0));
                yield entity == null ? "Entity (gone)" : "Entity " + entity.getName().getString() + " #" + entity.getId();
            }
            case "level" -> "Level " + level.dimension().location();
            case "server" -> "Server";
            default -> kind.replace('_', ' ') + " at " + target.getNumber("x", 0) + " " + target.getNumber("y", 0) + " " + target.getNumber("z", 0);
        };
    }

    /**
     * The attachment the target names, or null if it is gone. With {@code create}, a block or chunk attachment is made
     * when there is none yet, for attaching to it.
     */
    static Attachment resolve(ServerLevel level, DataNode target, boolean create) {
        if (target == null || !target.isObject()) {
            return null;
        }
        String kind = target.getString("kind", "");
        BlockPos pos = target.get("x") == null ? null : new BlockPos((int) target.getNumber("x", 0), (int) target.getNumber("y", 0), (int) target.getNumber("z", 0));
        return switch (kind) {
            case "block" -> pos == null ? null : create ? BlockAttachment.get(level, pos) : BlockAttachment.find(level, pos);
            case "block_entity" -> {
                BlockEntity blockEntity = pos == null ? null : level.getBlockEntity(pos);
                yield blockEntity == null ? null : BlockEntityAttachment.of(blockEntity);
            }
            case "chunk" -> pos == null || !level.isLoaded(pos) ? null : ChunkAttachment.of(level.getChunkAt(pos));
            case "entity" -> {
                Entity entity = level.getEntity((int) target.getNumber("entity", 0));
                yield entity == null ? null : EntityAttachment.of(entity);
            }
            case "level" -> LevelAttachment.of(level);
            case "server" -> ServerAttachment.of(level);
            default -> null;
        };
    }

    private static AttachmentType<?, ?> attachmentType(String kind) {
        return switch (kind) {
            case "block" -> EmpiricAttachments.BLOCK;
            case "block_entity" -> EmpiricAttachments.BLOCK_ENTITY;
            case "chunk" -> EmpiricAttachments.CHUNK;
            case "entity" -> EmpiricAttachments.ENTITY;
            case "level" -> EmpiricAttachments.LEVEL;
            case "server" -> EmpiricAttachments.SERVER;
            default -> null;
        };
    }

    private static final class Viewing {

        final DataNode target;
        String last;

        Viewing(DataNode target, String last) {
            this.target = target;
            this.last = last;
        }
    }
}
