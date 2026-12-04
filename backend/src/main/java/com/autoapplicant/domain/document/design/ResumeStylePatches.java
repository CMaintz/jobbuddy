package com.autoapplicant.domain.document.design;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Applies a style patch the way the builder does, so a patch can be judged by its result. */
final class ResumeStylePatches {

    private static final ResumeDesign.Theme NO_THEME = new ResumeDesign.Theme(null, null, null, null, null, null);
    private static final ResumeDesign.SectionStyle NO_STYLE = new ResumeDesign.SectionStyle(null, null, null, null, null);

    private ResumeStylePatches() {}

    /**
     * {@code current} with the patch over it: each named field of a theme or section style
     * replaces the current one, and each named list replaces the whole list. Absent lists and
     * maps come back empty, so "none" and "empty" compare equal.
     */
    static ResumeStyle applyTo(ResumeStyle patch, ResumeStyle current) {
        return new ResumeStyle(
                theme(patch.theme(), current.theme()),
                sectionStyles(patch.sectionStyles(), current.sectionStyles()),
                list(patch.mainOrder(), current.mainOrder()),
                list(patch.sideOrder(), current.sideOrder()),
                list(patch.hidden(), current.hidden()));
    }

    private static ResumeDesign.Theme theme(ResumeDesign.Theme patch, ResumeDesign.Theme current) {
        ResumeDesign.Theme p = patch != null ? patch : NO_THEME;
        ResumeDesign.Theme c = current != null ? current : NO_THEME;
        return new ResumeDesign.Theme(or(p.color(), c.color()), or(p.textColor(), c.textColor()),
                or(p.font(), c.font()), or(p.scale(), c.scale()), or(p.lineSpacing(), c.lineSpacing()),
                or(p.sectionSpacing(), c.sectionSpacing()));
    }

    private static Map<String, ResumeDesign.SectionStyle> sectionStyles(
            Map<String, ResumeDesign.SectionStyle> patch, Map<String, ResumeDesign.SectionStyle> current) {
        Map<String, ResumeDesign.SectionStyle> merged = new LinkedHashMap<>();
        if (current != null) current.forEach((id, style) -> merged.put(id, style != null ? style : NO_STYLE));
        if (patch != null) {
            patch.forEach((id, style) -> merged.put(id, style(style, merged.getOrDefault(id, NO_STYLE))));
        }
        merged.values().removeIf(NO_STYLE::equals);
        return merged;
    }

    private static ResumeDesign.SectionStyle style(ResumeDesign.SectionStyle patch, ResumeDesign.SectionStyle current) {
        ResumeDesign.SectionStyle p = patch != null ? patch : NO_STYLE;
        return new ResumeDesign.SectionStyle(or(p.font(), current.font()), or(p.bold(), current.bold()),
                or(p.italic(), current.italic()), or(p.color(), current.color()), or(p.scale(), current.scale()));
    }

    private static List<String> list(List<String> patch, List<String> current) {
        List<String> value = patch != null ? patch : current;
        return value != null ? value : List.of();
    }

    private static <T> T or(T patch, T current) {
        return patch != null ? patch : current;
    }
}
