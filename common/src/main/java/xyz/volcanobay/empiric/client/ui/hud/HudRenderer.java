package xyz.volcanobay.empiric.client.ui.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.thing.FieldCondition;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.ui.HudEntry;
import xyz.volcanobay.empiric.api.ui.HudLayouts;
import xyz.volcanobay.empiric.api.ui.UiLayouts;
import xyz.volcanobay.empiric.client.ui.ClientUiHost;
import xyz.volcanobay.empiric.client.ui.GuiCanvas;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.blueprint.BlueprintNode;
import xyz.volcanobay.empiric.core.ui.blueprint.Blueprints;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Draws the layouts of {@link HudLayouts} on the HUD. The loader calls {@link #render} every frame, and the client tick
 * calls {@link #tick}.
 */
public final class HudRenderer {

    private static final class Holder {
        @Nullable Module<?> source;
        UiRoot root;
        @Nullable Object whenValue;
        boolean holding;
        int width = -1;
        int height = -1;
    }

    private static final Map<String, Holder> HOLDERS = new HashMap<>();
    private static final Set<String> FAILED = new HashSet<>();
    private static final Set<String> REPORTED = new HashSet<>();
    private static int generation = -1;
    private static @Nullable ClientUiHost host;

    private HudRenderer() {
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (generation != HudLayouts.generation()) {
            generation = HudLayouts.generation();
            clear();
        }
        if (player == null || minecraft.level == null) {
            clear();
            return;
        }
        Thing aimed = null;
        boolean aimedLooked = false;
        Set<String> live = new HashSet<>();
        for (DataEntry<HudEntry> entry : HudLayouts.entries()) {
            HudEntry hud = entry.value();
            if (FAILED.contains(entry.id())) {
                continue;
            }
            if (hud.target.equals("aimed") && !aimedLooked) {
                aimed = Actions.aimed(player);
                aimedLooked = true;
            }
            Thing thing = thing(hud, player, aimed);
            Module<?> source = module(hud.target, player, thing, hud.module);
            boolean present = hud.module.isEmpty() ? hud.target.equals("player") : source != null;
            if (!present) {
                continue;
            }
            live.add(entry.id());
            Holder holder = HOLDERS.get(entry.id());
            if (holder == null || holder.source != source) {
                if (holder != null) {
                    holder.root.dispose();
                    HOLDERS.remove(entry.id());
                }
                holder = build(entry, source);
                if (holder == null) {
                    continue;
                }
                HOLDERS.put(entry.id(), holder);
            }
            holder.whenValue = whenValue(hud, player, thing);
            holder.holding = HudLayouts.holds(hud.holding, player.getMainHandItem());
            holder.root.tick();
            Widget content = holder.root.content();
            int width = content.measuredWidth();
            int height = content.measuredHeight();
            if (width != holder.width || height != holder.height) {
                holder.width = width;
                holder.height = height;
                holder.root.resize(width, height);
            }
            holder.root.ensureLayout();
        }
        Iterator<Map.Entry<String, Holder>> iterator = HOLDERS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Holder> held = iterator.next();
            if (!live.contains(held.getKey())) {
                held.getValue().root.dispose();
                iterator.remove();
            }
        }
    }

    public static void render(GuiGraphics graphics, float partialTick) {
        if (HOLDERS.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || player.isSpectator()) {
            return;
        }
        GuiCanvas canvas = null;
        for (DataEntry<HudEntry> entry : HudLayouts.entries()) {
            Holder holder = HOLDERS.get(entry.id());
            if (holder == null) {
                continue;
            }
            HudEntry hud = entry.value();
            if (!HudLayouts.visible(hud, true, holder.whenValue, holder.holding, minecraft.screen != null, minecraft.options.hideGui)) {
                continue;
            }
            if (canvas == null) {
                canvas = new GuiCanvas(graphics, host().font(), minecraft.font);
            }
            Vector2i corner = HudLayouts.place(hud, graphics.guiWidth(), graphics.guiHeight(), holder.width, holder.height);
            canvas.push();
            canvas.translate(corner.x, corner.y);
            holder.root.renderContent(canvas, partialTick);
            canvas.pop();
        }
        if (canvas != null) {
            canvas.finish();
        }
    }

    private static ClientUiHost host() {
        if (host == null) {
            host = new ClientUiHost(Minecraft.getInstance().font, () -> {
            });
        }
        return host;
    }

    private static void clear() {
        for (Holder holder : HOLDERS.values()) {
            holder.root.dispose();
        }
        HOLDERS.clear();
        FAILED.clear();
        REPORTED.clear();
    }

    private static @Nullable Holder build(DataEntry<HudEntry> entry, @Nullable Module<?> source) {
        String id = entry.id();
        BlueprintNode node = UiLayouts.get(entry.value().layout);
        if (node == null) {
            Empiric.LOGGER.error("HUD {} is left out, there is no layout {}", id, entry.value().layout);
            FAILED.add(id);
            return null;
        }
        try {
            Widget content = Blueprints.build(node, Blueprints.Context.lenient(source, problem -> {
                if (REPORTED.add(id + problem)) {
                    Empiric.LOGGER.warn("HUD {} layout problem, {}", id, problem);
                }
            }));
            Holder holder = new Holder();
            holder.source = source;
            holder.root = new UiRoot(content, source, host());
            return holder;
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("HUD {} is left out, its layout couldn't be built, {}", id, e.getMessage());
            FAILED.add(id);
            return null;
        }
    }

    private static @Nullable Thing thing(HudEntry hud, LocalPlayer player, @Nullable Thing aimed) {
        return switch (hud.target) {
            case "main_hand" -> HeldThings.get(player, InteractionHand.MAIN_HAND);
            case "off_hand" -> HeldThings.get(player, InteractionHand.OFF_HAND);
            case "aimed" -> aimed;
            default -> null;
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static @Nullable Module<?> module(String target, LocalPlayer player, @Nullable Thing thing, String moduleId) {
        if (moduleId.isEmpty()) {
            return null;
        }
        if (target.equals("player")) {
            ModuleType type = EmpiricCore.modules().type(moduleId);
            return type == null ? null : (Module<?>) EntityAttachment.of(player).modules().get(type);
        }
        return thing == null ? null : ModuleFields.module(thing, moduleId);
    }

    private static @Nullable Object whenValue(HudEntry hud, LocalPlayer player, @Nullable Thing thing) {
        FieldRef ref = FieldCondition.parse(hud.when).ref();
        if (ref == null) {
            return null;
        }
        if (hud.target.equals("player")) {
            Module<?> module = module(hud.target, player, null, ref.module());
            return module == null ? null : ModuleFields.read(module, ref.field());
        }
        return thing == null ? null : ref.read(thing);
    }
}
