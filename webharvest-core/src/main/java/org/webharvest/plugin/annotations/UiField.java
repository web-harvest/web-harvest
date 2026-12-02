package org.webharvest.plugin.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares UI-specific metadata for a plugin attribute so downstream editors
 * (desktop IDE, VS Code extension, etc.) can render the appropriate control,
 * grouping, and helper text without relying on hard-coded heuristics.
 *
 * <p>The annotation is repeatable and can be attached to a plugin class once
 * per attribute. The {@code attribute} value must match the attribute name
 * defined in {@link org.webharvest.plugin.PluginConfigurationSchema}.</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(UiFields.class)
public @interface UiField {

    /**
     * Name of the attribute this metadata applies to.
     *
     * @return configuration attribute name
     */
    String attribute();

    /**
     * Preferred field kind to render in property editors.
     *
     * @return preferred editor control kind
     */
    UiFieldKind kind() default UiFieldKind.TEXT;

    /**
     * Optional grouping hint used to cluster related fields.
     *
     * @return field group name, or an empty string when no group is specified
     */
    String group() default "";

    /**
     * Display order within the group (ascending).
     *
     * @return display order; lower values are displayed first
     */
    int order() default 0;

    /**
     * Helper text shown below the editor.
     *
     * @return helper text, or an empty string when no helper text is specified
     */
    String helperText() default "";

    /**
     * Placeholder hint rendered inside the editor.
     *
     * @return placeholder text, or an empty string when unspecified
     */
    String placeholder() default "";

    /**
     * Localization key for the field label (optional).
     *
     * @return label localization key, or an empty string when unspecified
     */
    String localizationKey() default "";

    /**
     * Localization key for the helper text (optional).
     *
     * @return helper-text localization key, or an empty string when unspecified
     */
    String helperTextKey() default "";

    /**
     * Localization key for the placeholder (optional).
     *
     * @return placeholder localization key, or an empty string when unspecified
     */
    String placeholderKey() default "";

    /**
     * Indicates the field can open an expression builder.
     *
     * @return {@code true} when expression-builder tooling is supported
     */
    boolean expressionCapable() default false;

    /**
     * Optional format descriptor (e.g., {@code "regex"}, {@code "json"}).
     *
     * @return format identifier, or an empty string when unspecified
     */
    String format() default "";

    /**
     * Minimum string length validation hint (-1 = unset).
     *
     * @return minimum length hint, or {@code -1} when unset
     */
    int minLength() default -1;

    /**
     * Maximum string length validation hint (-1 = unset).
     *
     * @return maximum length hint, or {@code -1} when unset
     */
    int maxLength() default -1;

    /**
     * Whether the field is considered "advanced" and hidden by default.
     *
     * @return {@code true} when the field is marked as advanced
     */
    boolean advanced() default false;
}
