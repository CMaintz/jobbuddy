package com.autoapplicant.domain.document.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** A stored CV layout spec is untrusted: anything outside the closed vocabulary is refused. */
class CvLayoutSpecTest {

    /**
     * Bug caught: the validator checks only the keys it knows and lets anything else through
     * (an unknown key, a nested unknown key, a wrong type, an out-of-range number, a colour
     * that is not plain hex), so crafted values reach the renderer.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSpecs")
    void rejectsSpecsOutsideTheVocabulary(String why, Map<String, Object> spec) {
        assertThatThrownBy(() -> CvLayoutSpec.parse(spec)).isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> invalidSpecs() {
        return Stream.of(
                Arguments.of("unknown top-level key", Map.of("script", "x")),
                Arguments.of("unknown nested key", Map.of("header", Map.of("style", "band", "html", "<b>"))),
                Arguments.of("colour with Typst code", Map.of("palette", Map.of("accent", "#fff\") + read(\"x"))),
                Arguments.of("named colour", Map.of("palette", Map.of("text", "red"))),
                Arguments.of("tracking past the cap", Map.of("headings", Map.of("tracking", 0.3))),
                Arguments.of("negative tracking", Map.of("headings", Map.of("tracking", -0.5))),
                Arguments.of("three columns", Map.of("columns", 3)),
                Arguments.of("fractional columns", Map.of("columns", 1.5)),
                Arguments.of("columns as text", Map.of("columns", "2")),
                Arguments.of("side too wide", Map.of("side", Map.of("width", 90))),
                Arguments.of("unknown side position", Map.of("side", Map.of("position", "top"))),
                Arguments.of("unknown header style", Map.of("header", Map.of("style", "neon"))),
                Arguments.of("text scale out of range", Map.of("typography", Map.of("scale", 40))),
                Arguments.of("icons as text", Map.of("icons", "yes")),
                Arguments.of("section not an object", Map.of("headings", "upper")),
                Arguments.of("unknown section id", Map.of("sections", Map.of("main", List.of("summary", "secrets")))),
                Arguments.of("section placed twice", Map.of("sections",
                        Map.of("main", List.of("skills"), "side", List.of("skills")))),
                Arguments.of("side sections in one column", Map.of("columns", 1,
                        "sections", Map.of("main", List.of("summary"), "side", List.of("skills")))));
    }

    /** Bug caught: a valid value is read from the wrong key or dropped, so the spec's choice never applies. */
    @Test
    void keepsEveryChoiceOfAValidSpec() {
        CvLayoutSpec spec = CvLayoutSpec.parse(Map.of(
                "columns", 2,
                "side", Map.of("width", 28, "position", "left", "fill", "solid"),
                "header", Map.of("style", "band", "photo", "none"),
                "sections", Map.of("main", List.of("experience"), "side", List.of("skills", "languages")),
                "headings", Map.of("transform", "none", "rule", false, "accent", false, "tracking", 0.1),
                "typography", Map.of("scale", 0.9, "headingScale", 1.3),
                "palette", Map.of("accent", "#1D4ED8", "text", "#111827"),
                "dividers", Map.of("sections", true, "columns", true),
                "icons", false));

        assertThat(spec).isEqualTo(new CvLayoutSpec(2,
                new CvLayoutSpec.Side(28, "left", "solid"),
                new CvLayoutSpec.Header("band", "none"),
                new CvLayoutSpec.Sections(List.of("experience"), List.of("skills", "languages")),
                new CvLayoutSpec.Headings("none", false, false, 0.1),
                new CvLayoutSpec.Typography(0.9, 1.3),
                new CvLayoutSpec.Palette("#1d4ed8", "#111827"),
                new CvLayoutSpec.Dividers(true, true),
                false));
    }

    /**
     * Bug caught: a client that sends unset lists as null gets them read as empty columns, so the
     * CV prints only its header.
     */
    @Test
    void sectionListsSentAsNullShowEverySection() {
        Map<String, Object> sections = new HashMap<>();
        sections.put("main", null);
        sections.put("side", null);

        CvLayoutSpec spec = CvLayoutSpec.parse(Map.of("sections", sections));

        assertThat(spec.sections().main()).isNotEmpty();
        assertThat(spec.sections().side()).isNotEmpty();
    }

    /** Bug caught: a one-column spec without sections falls back to the two-column split and loses the side ones. */
    @Test
    void oneColumnWithoutSectionsPlacesEverySectionInMain() {
        CvLayoutSpec spec = CvLayoutSpec.parse(Map.of("columns", 1));

        assertThat(spec.sections().main()).containsExactlyElementsOf(CvLayoutSpec.SECTION_IDS);
        assertThat(spec.sections().side()).isEmpty();
    }
}
