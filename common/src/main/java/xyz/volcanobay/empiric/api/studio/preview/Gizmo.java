package xyz.volcanobay.empiric.api.studio.preview;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a value in module or type module data as something Studio's Preview shows and edits, such as a point, a box or
 * an area light's bounds. Mods write no Preview code for it, since Preview finds the annotation on the data of every
 * module and type module a prototype uses.
 * <p>
 * On a field or record component, it marks that value, or each element when the field is a list. On a record or class,
 * every field of that type is a gizmo of the same kind, unless the field has its own {@code @Gizmo}.
 * <p>
 * The value in the data has to be in the shape the kind reads, see {@link GizmoKinds}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.TYPE})
public @interface Gizmo {

    /**
     * The id of the {@link GizmoKind}, such as {@code empiric:area}.
     */
    String value();

    /**
     * The outline colour, as RGB or ARGB, or 0 for the kind's own colour.
     */
    int color() default 0;

    /**
     * The name shown in Preview, or empty to use the name of the field.
     */
    String label() default "";
}
