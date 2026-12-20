package xyz.volcanobay.empiric.client.studio.preview.builtin;

import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Outlines the attachments type module's attachments, with buttons to add and remove them.
 */
public final class AttachmentsPreview implements PreviewContributor {

    private static final int ATTACHMENT_COLOR = 0xFF66D9EF;

    private final PreviewContributor list = PreviewContributor.list(PartModules.ATTACHMENTS, "attachments", attachments -> attachments.attachments,
            (scene, spec, index, path) -> shownByHold(scene, spec) ? null : item(spec, path),
            EnumSet.of(PreviewScene.Mode.PART, PreviewScene.Mode.BLOCK));

    private static boolean shownByHold(PreviewScene scene, PointSpec spec) {
        return scene.flag(HoldPreview.HELD) && (spec.id.equals(ThingAttachments.HELD) || spec.id.equals(ThingAttachments.FOREGRIP));
    }

    private static PreviewItem item(PointSpec spec, List<String> path) {
        return new PreviewItem(path, "attachment " + spec.id, ThingAttachments.frame(spec), PartModulePreviews.centred(1.5, 1.5, 1.5), ATTACHMENT_COLOR, PreviewEdits.SOCKET, null);
    }

    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        list.collect(scene, out);
    }

    @Override
    public void tools(PreviewScene scene, PreviewTools tools) {
        tools.button("Add attachment", "Adds a named point where the part plugs into a socket that accepts it", () -> addAttachment(scene));
        tools.button("Remove attachment", "Removes the selected attachment", () -> removeAttachment(scene));
    }

    private static List<String> listPath() {
        return List.of("modules", PartModules.ATTACHMENTS.id(), "attachments");
    }

    private void addAttachment(PreviewScene scene) {
        StudioDocument document = scene.document();
        PartType type = scene.type();
        if (document == null || !document.writable() || type == null || scene.entity() != null) {
            return;
        }
        List<String> path = listPath();
        DataNode current = document.effective(path);
        DataNode next = current == null || !current.isArray() ? DataNode.array() : current.copy();
        int number = next.elements().size() + 1;
        while (ThingAttachments.get(type, "attachment" + number) != null) {
            number++;
        }
        DataNode attachment = DataNode.object();
        attachment.put("id", DataNode.of("attachment" + number));
        attachment.put("x", PreviewValues.clean(type.width() / 2f));
        attachment.put("y", PreviewValues.clean(type.height() / 2f));
        attachment.put("z", PreviewValues.clean(type.depth() / 2f));
        next.add(attachment);
        document.set(path, next);
        scene.select(List.of("modules", PartModules.ATTACHMENTS.id(), "attachments", Integer.toString(next.elements().size() - 1)));
    }

    private void removeAttachment(PreviewScene scene) {
        StudioDocument document = scene.document();
        PreviewItem item = scene.selectedItem();
        if (document == null || !document.writable() || item == null || !item.path().contains(PartModules.ATTACHMENTS.id())) {
            return;
        }
        List<String> path = item.path().subList(0, item.path().size() - 1);
        DataNode current = document.effective(path);
        if (current == null || !current.isArray()) {
            return;
        }
        int index = Integer.parseInt(item.path().get(item.path().size() - 1));
        document.set(List.copyOf(path), DataNode.withoutElement(current, index));
        scene.select(null);
    }
}
