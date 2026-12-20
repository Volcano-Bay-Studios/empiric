package xyz.volcanobay.empiric.client.studio;

import net.minecraft.client.Minecraft;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.ui.UiScreenType;
import xyz.volcanobay.empiric.api.ui.UiScreens;
import xyz.volcanobay.empiric.client.editor.layout.EditorEnvironment;
import xyz.volcanobay.empiric.client.editor.layout.LayoutEditorView;
import xyz.volcanobay.empiric.client.editor.layout.LayoutEdits;
import xyz.volcanobay.empiric.client.ui.ClientUiHost;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.ui.UiHost;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.blueprint.BlueprintNode;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Length;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LayoutFileEditor {

    private static final int HEIGHT = 420;

    private LayoutFileEditor() {
    }

    static Widget create(StudioDocument document, StudioContext view) {
        Widget column = new Widget().layout(FlexLayout.column(4).align(Align.STRETCH));
        if (document.schema() != null) {
            column.add(view.form(document, document.schema(), null));
        }
        LayoutEditorView editor = LayoutEditorView.embedded(new Environment());
        editor.height(Length.px(HEIGHT));
        long[] shown = {-1};
        Runnable load = () -> {
            DataNode root = document.content().get("root");
            BlueprintNode tree = root != null && root.isObject() ? BlueprintNode.parse(root) : LayoutEdits.starter();
            editor.embed(document.id(), tree, 320, 200, type -> true, (type, name) -> true, changed -> {
                document.set(List.of("root"), changed.write());
                shown[0] = document.version;
            });
            shown[0] = document.version;
        };
        load.run();
        editor.watch(() -> document.version, version -> {
            if (version != shown[0]) {
                load.run();
            }
        });
        column.add(editor);
        return column;
    }

    private static final class Environment implements EditorEnvironment {

        @Override
        public UiHost previewHost() {
            return new ClientUiHost(Minecraft.getInstance().font, () -> {
            });
        }

        @Override
        public List<Module<?>> modules() {
            List<Module<?>> modules = new ArrayList<>();
            Set<Object> seen = new HashSet<>();
            for (UiScreenType<?> screen : UiScreens.all()) {
                if (seen.add(screen.moduleType())) {
                    EmpiricCore.modules().forEach(Side.CLIENT, screen.moduleType(), modules::add);
                }
            }
            return modules;
        }
    }
}
