package org.webharvest.plugin.annotations;

/**
 * Enumerates UI field kinds that the metadata catalog can expose to downstream
 * editors (Visual Designer, VS Code extension, etc.). Kept intentionally small
 * and technology-agnostic so that different host shells can map the value to
 * their preferred widgets.
 */
public enum UiFieldKind {
    /** A single-line text input. */
    TEXT,
    /** A multi-line text input. */
    TEXTAREA,
    /** A control for choosing among values offered by the consuming editor. */
    SELECT,
    /** A control for editing a boolean value. */
    BOOLEAN,
    /** An input intended for an expression. */
    EXPRESSION,
    /** An editor intended for source code or script content. */
    CODE,
    /** A control for entering a numeric value. */
    NUMBER,
    /** A slider-style control for a numeric value. */
    SLIDER,
    /** An input intended for a URL value. */
    URL,
    /** An editor intended for JSON content. */
    JSON
}
