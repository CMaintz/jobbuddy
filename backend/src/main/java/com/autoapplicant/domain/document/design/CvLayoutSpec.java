package com.autoapplicant.domain.document.design;

import java.util.List;
import java.util.Map;

/**
 * A CV layout described as data, which the renderer's {@code custom} layout lays out. The
 * vocabulary is closed: every key and value is one of the few listed here, so a spec can only
 * choose between arrangements the renderer already draws well. A stored spec is untrusted input,
 * so {@link #parse} validates it on every render and fills in a default for every key left out.
 *
 * <pre>{@code
 * {
 *   "columns": 2,                                          // 1 or 2
 *   "side": {"width": 32, "position": "left", "fill": "tint"}, // width 25-40 (% of the page),
 *                                                          // left|right, none|tint|solid
 *   "header": {"style": "rule", "photo": "right"},         // plain|rule|band, left|right|none
 *   "sections": {"main": ["summary", "experience"], "side": ["skills"]},
 *   "headings": {"transform": "uppercase", "rule": true, "accent": true, "tracking": 0.08},
 *   "typography": {"scale": 1.0, "headingScale": 1.1},     // 0.85-1.2, 0.8-1.5
 *   "palette": {"accent": "#1d4ed8", "text": "#111827"},   // #rrggbb
 *   "dividers": {"sections": false, "columns": true},
 *   "icons": true
 * }
 * }</pre>
 *
 * <p>Sections are placed by id ({@link #SECTION_IDS}), each at most once, and print in the order
 * listed; a section the spec leaves out is not printed, and one the user hid stays hidden. A
 * one-column spec has no side sections. Without either list, every section is shown.
 *
 * @param columns 1 or 2
 * @param icons whether contact details, strengths and links carry their icons
 */
public record CvLayoutSpec(
        int columns,
        Side side,
        Header header,
        Sections sections,
        Headings headings,
        Typography typography,
        Palette palette,
        Dividers dividers,
        boolean icons) {

    public static final List<String> SECTION_IDS = List.of("summary", "experience", "education", "projects",
            "skills", "languages", "certifications", "strengths", "socials", "custom");

    /**
     * Letter-spacing above this makes PDF text extraction read an uppercase heading as single
     * letters, so an ATS no longer finds the word.
     */
    public static final double MAX_TRACKING_EM = 0.1;

    /** @param width share of the page width in percent */
    public record Side(double width, String position, String fill) {}

    public record Header(String style, String photo) {}

    public record Sections(List<String> main, List<String> side) {}

    /** @param tracking letter-spacing in em, 0 to {@link #MAX_TRACKING_EM} */
    public record Headings(String transform, boolean rule, boolean accent, double tracking) {}

    /**
     * @param scale multiplies the design's text scale
     * @param headingScale sizes headings on top of that
     */
    public record Typography(double scale, double headingScale) {}

    /** Colours as {@code #rrggbb}; null keeps the design's own colour. */
    public record Palette(String accent, String text) {}

    public record Dividers(boolean sections, boolean columns) {}

    /**
     * The spec as validated data with every omitted key at its default; null or empty gives the
     * default layout.
     *
     * @throws IllegalArgumentException when the spec has a key, type or value outside the
     *     vocabulary. The message names the offending key's path but never echoes the value.
     */
    public static CvLayoutSpec parse(Map<String, ?> raw) {
        return CvLayoutSpecParser.parse(raw);
    }

    /**
     * The vocabulary {@link #parse} accepts, one key per line with its values, default and
     * meaning, in English. Built from the same declarations the parser checks against, so a
     * prompt that includes it cannot offer a key or value the parser refuses.
     */
    public static String vocabulary() {
        return CvLayoutVocabulary.describe();
    }
}
