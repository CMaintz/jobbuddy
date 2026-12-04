package com.autoapplicant.domain.document.design;

import com.autoapplicant.domain.document.design.ResumeStyleRejectedException.Reason;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a style patch may set: exactly what the builder's own controls can produce. The renderer
 * clamps wider ranges, but a value it would clamp could still be saved into her draft, where the
 * controls cannot show it; so a patch outside these bounds is refused, never clamped.
 */
public final class ResumeStyleRules {

    /**
     * The fonts the builder's picker offers (frontend {@code FONT_FAMILIES}). The renderer also
     * knows a few retired names for old drafts; the picker cannot show those, so they are out.
     */
    public static final List<String> OFFERED_FONTS = List.of(
            "Inter", "Roboto", "Open Sans", "Lato", "Nunito", "Poppins", "Montserrat", "Source Sans 3",
            "Noto Sans", "Georgia", "Times New Roman", "Merriweather", "Playfair Display", "Lora", "Arial",
            "Courier New", "JetBrains Mono");

    /** The builder stores text size as sm, md, lg or xl; these are the scales they render at. */
    public static final List<Double> SCALE_LEVELS = List.of(0.85, 1.0, 1.15, 1.3);

    public static final Bounds LINE_SPACING = new Bounds(1.0, 2.2);
    public static final Bounds SECTION_SPACING = new Bounds(8, 48);
    public static final Bounds SECTION_SCALE = new Bounds(0.7, 1.4);

    /** The builder's typography list (frontend {@code TYPOGRAPHY_SECTIONS}) has these beyond the columns. */
    private static final Set<String> STYLED_OUTSIDE_COLUMNS = Set.of("header", "custom");
    private static final ResumeStyle EMPTY = new ResumeStyle(null, null, null, null, null);

    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    /** Slack for a level the model writes as 1.15 and arrives as 1.1499999. */
    private static final double LEVEL_TOLERANCE = 1e-6;

    /** An inclusive range of one control. */
    public record Bounds(double min, double max) {
        boolean contains(double value) {
            return value >= min && value <= max;
        }
    }

    private ResumeStyleRules() {}

    /**
     * Checks a patch against the CV's current style.
     *
     * @throws ResumeStyleRejectedException {@code EMPTY} when the patch changes nothing,
     *     {@code INVALID} when any value is outside its control or names a section the CV lacks
     */
    public static void check(ResumeStyle patch, ResumeStyle current) {
        if (patch == null) throw nothingChanges();
        Set<String> sections = sectionIds(current);
        checkTheme(patch.theme());
        checkSectionStyles(patch.sectionStyles(), styleableIds(current, sections));
        checkOrder(patch, current, sections);
        checkHidden(patch.hidden(), sections);
        // Judged on the result, not the patch: a model that cannot help often echoes current
        // values or sends an empty section style instead of {}, which would preview as no change.
        if (ResumeStylePatches.applyTo(patch, current).equals(ResumeStylePatches.applyTo(EMPTY, current))) {
            throw nothingChanges();
        }
    }

    private static ResumeStyleRejectedException nothingChanges() {
        return new ResumeStyleRejectedException(Reason.EMPTY, "The request changes no design setting");
    }

    /**
     * Sections a style may name: the column sections, plus the header and custom sections, which
     * the builder styles although no column lists them, plus any she has styled already.
     */
    private static Set<String> styleableIds(ResumeStyle current, Set<String> sections) {
        Set<String> ids = new HashSet<>(sections);
        ids.addAll(STYLED_OUTSIDE_COLUMNS);
        if (current.sectionStyles() != null) ids.addAll(current.sectionStyles().keySet());
        return ids;
    }

    private static void checkTheme(ResumeDesign.Theme theme) {
        if (theme == null) return;
        checkColor(theme.color());
        checkColor(theme.textColor());
        checkFont(theme.font());
        if (theme.scale() != null && SCALE_LEVELS.stream().noneMatch(l -> Math.abs(l - theme.scale()) < LEVEL_TOLERANCE)) {
            throw invalid("Text size must be one of " + SCALE_LEVELS);
        }
        checkBounds(theme.lineSpacing(), LINE_SPACING, "Line spacing");
        checkBounds(theme.sectionSpacing(), SECTION_SPACING, "Section spacing");
    }

    private static void checkSectionStyles(Map<String, ResumeDesign.SectionStyle> styles, Set<String> sections) {
        if (styles == null) return;
        styles.forEach((id, style) -> {
            if (!sections.contains(id)) throw invalid("No section '" + id + "' to style");
            if (style == null) throw invalid("Section style for '" + id + "' is empty");
            checkFont(style.font());
            checkColor(style.color());
            checkBounds(style.scale(), SECTION_SCALE, "Section text size");
        });
    }

    /** Both columns together must list every current section exactly once. */
    private static void checkOrder(ResumeStyle patch, ResumeStyle current, Set<String> sections) {
        if (patch.mainOrder() == null && patch.sideOrder() == null) return;
        List<String> ordered = new ArrayList<>(orElse(patch.mainOrder(), current.mainOrder()));
        ordered.addAll(orElse(patch.sideOrder(), current.sideOrder()));
        if (ordered.size() != sections.size() || !new HashSet<>(ordered).equals(sections)) {
            throw invalid("The section order must list every section exactly once");
        }
    }

    private static void checkHidden(List<String> hidden, Set<String> sections) {
        if (hidden != null && !sections.containsAll(hidden)) {
            throw invalid("Only existing sections can be hidden");
        }
    }

    private static void checkColor(String color) {
        if (color != null && !HEX_COLOR.matcher(color).matches()) {
            throw invalid("Colours must be #rrggbb");
        }
    }

    private static void checkFont(String font) {
        if (font != null && !OFFERED_FONTS.contains(font)) {
            throw invalid("Font '" + font + "' is not offered");
        }
    }

    private static void checkBounds(Double value, Bounds bounds, String name) {
        if (value != null && !bounds.contains(value)) {
            throw invalid(name + " must be between " + bounds.min() + " and " + bounds.max());
        }
    }

    private static Set<String> sectionIds(ResumeStyle current) {
        Set<String> ids = new HashSet<>(orElse(current.mainOrder(), List.of()));
        ids.addAll(orElse(current.sideOrder(), List.of()));
        return ids;
    }

    private static List<String> orElse(List<String> value, List<String> fallback) {
        return value != null ? value : fallback;
    }

    private static ResumeStyleRejectedException invalid(String message) {
        return new ResumeStyleRejectedException(Reason.INVALID, message);
    }
}
