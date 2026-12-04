package com.autoapplicant.domain.document.design;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads a {@link CvLayoutSpec} out of the JSON the client sent (as Jackson's maps, lists,
 * strings, numbers and booleans). Strict on purpose: a key, type or value outside the
 * vocabulary is refused rather than repaired, because the spec is stored and replayed, and a
 * value quietly clamped today is one nobody notices is wrong.
 */
final class CvLayoutSpecParser {

    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final int MAX_SECTIONS = CvLayoutSpec.SECTION_IDS.size();

    private static final Set<String> TOP_KEYS = Set.of("columns", "side", "header", "sections", "headings",
            "typography", "palette", "dividers", "icons");

    private static final Range SIDE_WIDTH = new Range(25, 40);
    private static final Range TRACKING = new Range(0, CvLayoutSpec.MAX_TRACKING_EM);
    private static final Range SCALE = new Range(0.85, 1.2);
    private static final Range HEADING_SCALE = new Range(0.8, 1.5);

    private static final List<String> MAIN_DEFAULT =
            List.of("summary", "experience", "education", "projects", "custom");
    private static final List<String> SIDE_DEFAULT =
            List.of("skills", "languages", "certifications", "strengths", "socials");

    private record Range(double min, double max) {}

    private CvLayoutSpecParser() {}

    static CvLayoutSpec parse(Map<String, ?> raw) {
        Obj spec = new Obj("layout", raw, TOP_KEYS);
        int columns = spec.columns();
        return new CvLayoutSpec(
                columns,
                side(spec.object("side", Set.of("width", "position", "fill"))),
                header(spec.object("header", Set.of("style", "photo"))),
                sections(spec.object("sections", Set.of("main", "side")), columns),
                headings(spec.object("headings", Set.of("transform", "rule", "accent", "tracking"))),
                typography(spec.object("typography", Set.of("scale", "headingScale"))),
                palette(spec.object("palette", Set.of("accent", "text"))),
                dividers(spec.object("dividers", Set.of("sections", "columns"))),
                spec.bool("icons", true));
    }

    private static CvLayoutSpec.Side side(Obj side) {
        return new CvLayoutSpec.Side(side.number("width", SIDE_WIDTH, 32),
                side.oneOf("position", Set.of("left", "right"), "right"),
                side.oneOf("fill", Set.of("none", "tint", "solid"), "tint"));
    }

    private static CvLayoutSpec.Header header(Obj header) {
        return new CvLayoutSpec.Header(header.oneOf("style", Set.of("plain", "rule", "band"), "rule"),
                header.oneOf("photo", Set.of("left", "right", "none"), "right"));
    }

    private static CvLayoutSpec.Headings headings(Obj headings) {
        return new CvLayoutSpec.Headings(headings.oneOf("transform", Set.of("uppercase", "none"), "uppercase"),
                headings.bool("rule", true), headings.bool("accent", true),
                headings.number("tracking", TRACKING, 0.08));
    }

    private static CvLayoutSpec.Typography typography(Obj typography) {
        return new CvLayoutSpec.Typography(typography.number("scale", SCALE, 1),
                typography.number("headingScale", HEADING_SCALE, 1));
    }

    private static CvLayoutSpec.Palette palette(Obj palette) {
        return new CvLayoutSpec.Palette(palette.color("accent"), palette.color("text"));
    }

    private static CvLayoutSpec.Dividers dividers(Obj dividers) {
        return new CvLayoutSpec.Dividers(dividers.bool("sections", false), dividers.bool("columns", false));
    }

    /**
     * Without a {@code main} or {@code side} list every section is shown: split as the classic
     * layout splits them in two columns, all in main in one. With either, only the sections listed
     * are shown, and a list left out is an empty column.
     */
    private static CvLayoutSpec.Sections sections(Obj sections, int columns) {
        if (sections.isAbsent("main") && sections.isAbsent("side")) return defaultSections(columns);
        CvLayoutSpec.Sections placed = new CvLayoutSpec.Sections(sections.ids("main"), sections.ids("side"));
        requireFits(placed, columns);
        return placed;
    }

    private static CvLayoutSpec.Sections defaultSections(int columns) {
        return columns == 1
                ? new CvLayoutSpec.Sections(CvLayoutSpec.SECTION_IDS, List.of())
                : new CvLayoutSpec.Sections(MAIN_DEFAULT, SIDE_DEFAULT);
    }

    /** Each section prints once, and only a second column can hold side sections. */
    private static void requireFits(CvLayoutSpec.Sections placed, int columns) {
        if (columns == 1 && !placed.side().isEmpty()) throw invalid("layout.sections.side", "needs two columns");
        List<String> all = new ArrayList<>(placed.main());
        all.addAll(placed.side());
        if (new HashSet<>(all).size() != all.size()) throw invalid("layout.sections", "places a section twice");
    }

    private static IllegalArgumentException invalid(String path, String problem) {
        return new IllegalArgumentException("Invalid CV layout: " + path + " " + problem);
    }

    /** One JSON object of the spec, with the keys it may hold. An absent object reads as empty. */
    private record Obj(String path, Map<String, ?> values) {

        Obj(String path, Object raw, Set<String> allowed) {
            this(path, asMap(path, raw));
            for (Object key : values.keySet()) {
                // The key itself is untrusted, so it is not echoed back.
                if (!allowed.contains(key)) throw invalid(path, "has an unknown key");
            }
        }

        private static Map<String, ?> asMap(String path, Object raw) {
            if (raw == null) return Map.of();
            if (raw instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, ?> typed = (Map<String, ?>) map;
                return typed;
            }
            throw invalid(path, "is not an object");
        }

        /** Null reads as absent, as it does for every other key, so a client may send unset fields. */
        boolean isAbsent(String key) {
            return values.get(key) == null;
        }

        Obj object(String key, Set<String> allowed) {
            return new Obj(path + "." + key, values.get(key), allowed);
        }

        int columns() {
            Object v = values.get("columns");
            if (v == null) return 2;
            if (v instanceof Integer i && (i == 1 || i == 2)) return i;
            throw invalid(path + ".columns", "must be 1 or 2");
        }

        String oneOf(String key, Set<String> allowed, String fallback) {
            Object v = values.get(key);
            if (v == null) return fallback;
            if (v instanceof String s && allowed.contains(s)) return s;
            throw invalid(path + "." + key, "must be one of " + String.join(", ", allowed.stream().sorted().toList()));
        }

        boolean bool(String key, boolean fallback) {
            Object v = values.get(key);
            if (v == null) return fallback;
            if (v instanceof Boolean b) return b;
            throw invalid(path + "." + key, "must be true or false");
        }

        double number(String key, Range range, double fallback) {
            Object v = values.get(key);
            if (v == null) return fallback;
            if (v instanceof Number n) {
                double d = n.doubleValue();
                if (d >= range.min() && d <= range.max()) return d;
            }
            throw invalid(path + "." + key, "must be a number from " + range.min() + " to " + range.max());
        }

        String color(String key) {
            Object v = values.get(key);
            if (v == null) return null;
            if (v instanceof String s && HEX.matcher(s).matches()) return s.toLowerCase(Locale.ROOT);
            throw invalid(path + "." + key, "must be a #rrggbb colour");
        }

        List<String> ids(String key) {
            Object v = values.get(key);
            if (v == null) return List.of();
            if (!(v instanceof List<?> list) || list.size() > MAX_SECTIONS) {
                throw invalid(path + "." + key, "must be a list of section ids");
            }
            return list.stream().map(id -> sectionId(path + "." + key, id)).toList();
        }

        private static String sectionId(String path, Object id) {
            if (id instanceof String s && CvLayoutSpec.SECTION_IDS.contains(s)) return s;
            throw invalid(path, "holds an unknown section id");
        }
    }
}
