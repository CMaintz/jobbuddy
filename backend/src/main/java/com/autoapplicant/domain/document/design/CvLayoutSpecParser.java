package com.autoapplicant.domain.document.design;

import static com.autoapplicant.domain.document.design.CvLayoutVocabulary.DEFAULT_COLUMNS;

import com.autoapplicant.domain.document.design.CvLayoutVocabulary.Choice;
import com.autoapplicant.domain.document.design.CvLayoutVocabulary.Colour;
import com.autoapplicant.domain.document.design.CvLayoutVocabulary.Flag;
import com.autoapplicant.domain.document.design.CvLayoutVocabulary.Group;
import com.autoapplicant.domain.document.design.CvLayoutVocabulary.Num;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads a {@link CvLayoutSpec} out of the JSON the client sent (as Jackson's maps, lists,
 * strings, numbers and booleans), checking it against {@link CvLayoutVocabulary}. Strict on
 * purpose: a key, type or value outside the vocabulary is refused rather than repaired, because
 * the spec is stored and replayed, and a value quietly clamped today is one nobody notices is wrong.
 */
final class CvLayoutSpecParser {

    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final int MAX_SECTIONS = CvLayoutSpec.SECTION_IDS.size();

    private static final Set<String> TOP_KEYS = CvLayoutVocabulary.topKeys();
    private static final Set<String> SECTIONS_KEYS = Set.of("main", "side");

    private CvLayoutSpecParser() {}

    static CvLayoutSpec parse(Map<String, ?> raw) {
        Obj spec = new Obj("layout", raw, TOP_KEYS);
        int columns = spec.columns();
        Obj side = spec.object(CvLayoutVocabulary.SIDE);
        Obj header = spec.object(CvLayoutVocabulary.HEADER);
        Obj headings = spec.object(CvLayoutVocabulary.HEADINGS);
        Obj typography = spec.object(CvLayoutVocabulary.TYPOGRAPHY);
        Obj palette = spec.object(CvLayoutVocabulary.PALETTE);
        Obj dividers = spec.object(CvLayoutVocabulary.DIVIDERS);
        return new CvLayoutSpec(
                columns,
                new CvLayoutSpec.Side(side.number("width"), side.oneOf("position"), side.oneOf("fill")),
                new CvLayoutSpec.Header(header.oneOf("style"), header.oneOf("photo")),
                sections(new Obj("layout.sections", spec.values().get("sections"), SECTIONS_KEYS), columns),
                new CvLayoutSpec.Headings(headings.oneOf("transform"), headings.bool("rule"),
                        headings.bool("accent"), headings.number("tracking")),
                new CvLayoutSpec.Typography(typography.number("scale"), typography.number("headingScale")),
                new CvLayoutSpec.Palette(palette.color("accent"), palette.color("text")),
                new CvLayoutSpec.Dividers(dividers.bool("sections"), dividers.bool("columns")),
                spec.bool(CvLayoutVocabulary.ICONS));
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
                : new CvLayoutSpec.Sections(CvLayoutVocabulary.MAIN_DEFAULT, CvLayoutVocabulary.SIDE_DEFAULT);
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

    /**
     * One JSON object of the spec, with the keys it may hold. An absent object reads as empty.
     * {@code group} is null for the objects that are not a vocabulary group (the top level and
     * {@code sections}), which read their keys by hand.
     */
    private record Obj(String path, Map<?, ?> values, Group group) {

        Obj(String path, Object raw, Set<String> allowed) {
            this(path, asMap(path, raw, allowed), (Group) null);
        }

        private static Map<?, ?> asMap(String path, Object raw, Set<String> allowed) {
            if (raw == null) return Map.of();
            if (!(raw instanceof Map<?, ?> map)) throw invalid(path, "is not an object");
            for (Object key : map.keySet()) {
                // The key itself is untrusted, so it is not echoed back.
                if (!allowed.contains(key)) throw invalid(path, "has an unknown key");
            }
            return map;
        }

        /** Null reads as absent, as it does for every other key, so a client may send unset fields. */
        boolean isAbsent(String key) {
            return values.get(key) == null;
        }

        Obj object(Group of) {
            String child = path + "." + of.key();
            return new Obj(child, asMap(child, values.get(of.key()), of.keys()), of);
        }

        int columns() {
            Object v = values.get("columns");
            if (v == null) return DEFAULT_COLUMNS;
            if (v instanceof Integer i && (i == 1 || i == 2)) return i;
            throw invalid(path + ".columns", "must be 1 or 2");
        }

        String oneOf(String key) {
            Choice choice = group.field(key, Choice.class);
            Object v = values.get(key);
            if (v == null) return choice.fallback();
            if (v instanceof String s && choice.values().contains(s)) return s;
            throw invalid(path + "." + key, "must be one of " + String.join(", ", choice.values().stream().sorted().toList()));
        }

        boolean bool(String key) {
            return bool(group.field(key, Flag.class));
        }

        boolean bool(Flag flag) {
            Object v = values.get(flag.key());
            if (v == null) return flag.fallback();
            if (v instanceof Boolean b) return b;
            throw invalid(path + "." + flag.key(), "must be true or false");
        }

        double number(String key) {
            Num num = group.field(key, Num.class);
            Object v = values.get(key);
            if (v == null) return num.fallback();
            if (v instanceof Number n) {
                double d = n.doubleValue();
                if (d >= num.min() && d <= num.max()) return d;
            }
            throw invalid(path + "." + key, "must be a number from " + num.min() + " to " + num.max());
        }

        String color(String key) {
            // Kept though the result is unused: it fails fast when a colour is read here but never
            // declared in the vocabulary, which would leave it out of the builder's prompt.
            group.field(key, Colour.class);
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
