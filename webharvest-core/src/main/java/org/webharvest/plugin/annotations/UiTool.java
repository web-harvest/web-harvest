package org.webharvest.plugin.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares an auxiliary UI tool (e.g., HTTP inspector, expression builder) that
 * should be surfaced by metadata-driven editors when the annotated plugin is
 * selected.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(UiTools.class)
public @interface UiTool {

    /**
     * Implementation class of the tool. The client may lazy-load it by name.
     *
     * @return tool implementation class
     */
    Class<?> value();

    /**
     * Unique identifier (defaults to the simple class name).
     *
     * @return tool identifier, or an empty string to use the default
     */
    String id() default "";

    /**
     * Human-friendly label (defaults to synthesized name).
     *
     * @return display label, or an empty string to use the synthesized name
     */
    String label() default "";

    /**
     * Short description displayed in tooltips or menus.
     *
     * @return tool description, or an empty string when unspecified
     */
    String description() default "";

    /**
     * Optional icon resource (relative path or token).
     *
     * @return icon resource path or token, or an empty string when unspecified
     */
    String icon() default "";

    /**
     * Preferred placement (e.g., "panel", "modal", "inline").
     *
     * @return preferred tool placement
     */
    String placement() default "panel";
}
