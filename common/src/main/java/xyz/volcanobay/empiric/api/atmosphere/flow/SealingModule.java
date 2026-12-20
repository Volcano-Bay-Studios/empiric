package xyz.volcanobay.empiric.api.atmosphere.flow;

import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * The marker module of {@code FlowSystem.SEALING}. Subscribing to the type is what turns sealing on, so nothing needs
 * to attach it.
 */
public class SealingModule extends Module<LevelAttachment> {
}
