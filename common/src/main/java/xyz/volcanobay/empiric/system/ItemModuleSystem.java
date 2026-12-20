package xyz.volcanobay.empiric.system;

import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.api.attachment.ItemStackAttachment;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.data.ItemModules;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.util.function.Consumer;

public final class ItemModuleSystem {

    private ItemModuleSystem() {
    }

    public static ItemStackAttachment open(ItemStack stack) {
        ItemStackAttachment attachment = new ItemStackAttachment(stack);
        ItemModules modules = stack.get(EmpiricDataComponents.MODULES.get());
        if (modules != null) {
            WorldModuleSystem.decode(attachment, modules.data());
        }
        return attachment;
    }

    public static void close(ItemStackAttachment attachment) {
        ItemStack stack = attachment.stack();
        if (attachment.modules().isEmpty()) {
            stack.remove(EmpiricDataComponents.MODULES.get());
            return;
        }
        stack.set(EmpiricDataComponents.MODULES.get(), new ItemModules(WorldModuleSystem.encodeAll(attachment, type -> true)));
    }

    public static <M extends Module<ItemStackAttachment>> M read(ItemStack stack, ModuleType<M, ItemStackAttachment> type) {
        if (!stack.has(EmpiricDataComponents.MODULES.get())) {
            return null;
        }
        return open(stack).modules().get(type);
    }

    public static <M extends Module<ItemStackAttachment>> M modify(ItemStack stack, ModuleType<M, ItemStackAttachment> type, Consumer<M> action) {
        ItemStackAttachment attachment = open(stack);
        M module = EmpiricCore.modules().attach(attachment, type);
        action.accept(module);
        close(attachment);
        return module;
    }

    public static <M extends Module<ItemStackAttachment>> boolean remove(ItemStack stack, ModuleType<M, ItemStackAttachment> type) {
        if (!stack.has(EmpiricDataComponents.MODULES.get())) {
            return false;
        }
        ItemStackAttachment attachment = open(stack);
        boolean removed = EmpiricCore.modules().detach(attachment, type);
        close(attachment);
        return removed;
    }
}
