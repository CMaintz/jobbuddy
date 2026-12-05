package com.autoapplicant.domain.document.design;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The keys and values a {@link CvLayoutSpec} may hold, with their defaults and meanings, declared
 * once. {@link CvLayoutSpecParser} checks a spec against these declarations and {@link #describe}
 * writes them out for the AI layout builder's prompt, so a key or value added here reaches the
 * model without anyone editing the prompt.
 */
final class CvLayoutVocabulary {

    static final int DEFAULT_COLUMNS = 2;

    static final Group SIDE = new Group("side", "the second column; ignored with one column",
            new Num("width", 25, 40, 32, "its share of the page width in percent"),
            new Choice("position", "right", "which side of the page it sits on", "left", "right"),
            new Choice("fill", "tint", "its background: none, a light tint of the accent, or the solid accent",
                    "none", "tint", "solid"));
    static final Group HEADER = new Group("header", "the name and contact block at the top",
            new Choice("style", "rule", "plain text, a line under it, or a full-width coloured band",
                    "plain", "rule", "band"),
            new Choice("photo", "right", "where her photo sits, if she has one", "left", "right", "none"));
    static final Group HEADINGS = new Group("headings", "the section headings",
            new Choice("transform", "uppercase", "", "uppercase", "none"),
            new Flag("rule", true, "a line under each heading"),
            new Flag("accent", true, "headings in the accent colour"),
            new Num("tracking", 0, CvLayoutSpec.MAX_TRACKING_EM, 0.08, "letter-spacing in em"));
    static final Group TYPOGRAPHY = new Group("typography", "",
            new Num("scale", 0.85, 1.2, 1, "multiplies the text size"),
            new Num("headingScale", 0.8, 1.5, 1, "sizes headings on top of that"));
    static final Group PALETTE = new Group("palette",
            "colours that replace her theme's own; leave it out to keep her theme colours",
            new Colour("accent", "headings, rules and fills"),
            new Colour("text", "body text"));
    static final Group DIVIDERS = new Group("dividers", "",
            new Flag("sections", false, "a line between sections"),
            new Flag("columns", false, "a line between the two columns"));
    static final Flag ICONS = new Flag("icons", true, "icons on contact details, strengths and links");

    static final List<Group> GROUPS = List.of(SIDE, HEADER, HEADINGS, TYPOGRAPHY, PALETTE, DIVIDERS);

    static final List<String> MAIN_DEFAULT = List.of("summary", "experience", "education", "projects", "custom");
    static final List<String> SIDE_DEFAULT =
            List.of("skills", "languages", "certifications", "strengths", "socials");

    private CvLayoutVocabulary() {}

    /** The keys a spec's top level may hold. */
    static Set<String> topKeys() {
        Set<String> keys = new HashSet<>(Set.of("columns", "sections", ICONS.key()));
        GROUPS.forEach(g -> keys.add(g.key()));
        return Set.copyOf(keys);
    }

    /** One key per line with its values, default and meaning, in plain English for a model. */
    static String describe() {
        List<String> lines = new ArrayList<>();
        lines.add("- columns: 1 or 2 (default " + DEFAULT_COLUMNS + ").");
        for (Group group : GROUPS) {
            for (Field field : group.fields()) {
                lines.add("- " + group.key() + "." + field.key() + ": " + field.describe() + ".");
            }
            if (!group.meaning().isEmpty()) lines.add("  (" + group.key() + " is " + group.meaning() + ".)");
        }
        lines.add("- sections.main and sections.side: lists of section ids, printed in the order listed."
                + " The ids are " + String.join(", ", CvLayoutSpec.SECTION_IDS) + "."
                + " Each id appears at most once across both lists, and a section left out is not printed."
                + " With one column, sections.side must be empty."
                + " Leaving out both lists shows every section (main: " + String.join(", ", MAIN_DEFAULT)
                + "; side: " + String.join(", ", SIDE_DEFAULT) + ").");
        lines.add("- " + ICONS.key() + ": " + ICONS.describe() + ".");
        return String.join("\n", lines);
    }

    /** A number as a person writes it: 32 rather than 32.0. */
    private static String plain(double d) {
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }

    private static String withMeaning(String text, String meaning) {
        return meaning.isEmpty() ? text : text + "; " + meaning;
    }

    /** One JSON object of the spec and the fields it may hold. */
    record Group(String key, String meaning, List<Field> fields) {

        Group(String key, String meaning, Field... fields) {
            this(key, meaning, List.of(fields));
        }

        Set<String> keys() {
            return fields.stream().map(Field::key).collect(Collectors.toUnmodifiableSet());
        }

        <F extends Field> F field(String key, Class<F> type) {
            return fields.stream().filter(f -> f.key().equals(key)).map(type::cast).findFirst()
                    .orElseThrow(() -> new IllegalStateException(this.key + " has no field " + key));
        }
    }

    sealed interface Field permits Choice, Num, Flag, Colour {
        String key();

        String describe();
    }

    record Choice(String key, String fallback, String meaning, List<String> values) implements Field {

        Choice(String key, String fallback, String meaning, String... values) {
            this(key, fallback, meaning, List.of(values));
        }

        @Override
        public String describe() {
            return withMeaning("one of " + values.stream().map(v -> '"' + v + '"').collect(Collectors.joining(", "))
                    + " (default \"" + fallback + "\")", meaning);
        }
    }

    record Num(String key, double min, double max, double fallback, String meaning) implements Field {

        @Override
        public String describe() {
            return withMeaning("a number from " + plain(min) + " to " + plain(max)
                    + " (default " + plain(fallback) + ")", meaning);
        }
    }

    record Flag(String key, boolean fallback, String meaning) implements Field {

        @Override
        public String describe() {
            return withMeaning("true or false (default " + fallback + ")", meaning);
        }
    }

    record Colour(String key, String meaning) implements Field {

        @Override
        public String describe() {
            return withMeaning("a \"#rrggbb\" colour (default: her theme's)", meaning);
        }
    }
}
