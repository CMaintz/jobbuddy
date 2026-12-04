package com.autoapplicant.adapter.render;

import static com.autoapplicant.domain.document.design.ResumeDesigns.BULLET;
import static com.autoapplicant.domain.document.design.ResumeDesigns.NAME;
import static com.autoapplicant.domain.document.design.ResumeDesigns.ROLE;
import static com.autoapplicant.domain.document.design.ResumeDesigns.SKILL;
import static com.autoapplicant.domain.document.design.ResumeDesigns.SKILLS_HEADING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.domain.document.design.CvLayoutSpec;
import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeDesigns;
import com.autoapplicant.port.out.document.DocumentRendererPort.RenderedPdf;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The custom CV layout lays out what its spec says, as a text PDF. Rendered by the real CLI. */
class TypstCustomLayoutRenderTest {

    private static final String EDUCATION = "Cand.mag. i Kommunikation";
    private static final String LANGUAGE = "Dansk";
    private static final String UNPLACED_CERTIFICATION = "Prince2 Foundation";
    private static final String LINK = "linkedin.com/in/mette";
    /** Half an A4 page in points. */
    private static final float MIDDLE = 297.6f;

    /**
     * Bug caught: the spec is validated in a path the renderer does not take, so a crafted spec
     * reaches resume.typ on the PDF export or the preview.
     */
    @Test
    void invalidSpecIsRefusedOnExportAndPreview() {
        ResumeDesign design = custom(Map.of("headings", Map.of("tracking", 0.5)));
        TypstRendererAdapter adapter = TypstFixtures.adapter();

        assertThatThrownBy(() -> adapter.renderPdf(design)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.renderSvgPages(design)).isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * Bug caught: the two columns are laid out line by line across each other, or a section lands
     * in the wrong column, so a parser reads main and side text interleaved; or the spec's
     * section placement is ignored and an unplaced section still prints.
     */
    @Test
    void twoColumnSpecExtractsEachColumnInReadingOrder() throws IOException {
        RenderedPdf pdf = TypstFixtures.adapter().renderPdf(custom(twoColumns("right")));

        String text = flowed(TypstFixtures.text(pdf.bytes()));
        List<Integer> main = positions(text, BULLET, ROLE, EDUCATION);
        List<Integer> side = positions(text, SKILL, LANGUAGE);
        assertThat(text.indexOf(NAME)).isNotNegative().isLessThan(Math.min(main.get(0), side.get(0)));
        assertThat(main).isSorted();
        assertThat(side).isSorted();
        assertThat(main.get(main.size() - 1) < side.get(0) || side.get(side.size() - 1) < main.get(0))
                .as("main and side text do not interleave").isTrue();
        assertThat(text).doesNotContain(UNPLACED_CERTIFICATION);
        assertThat(pdf.pageCount()).isEqualTo(1);
    }

    /**
     * Bug caught: a section the spec moves to the other column keeps its rank from the builder's
     * old column list, so it prints among the first sections instead of where the spec puts it.
     */
    @Test
    void sectionMovedAcrossColumnsPrintsWhereTheSpecPutsIt() throws IOException {
        Map<String, Object> spec = Map.of("columns", 1,
                "sections", Map.of("main", List.of("summary", "experience", "skills")));

        String text = flowed(TypstFixtures.text(TypstFixtures.adapter().renderPdf(custom(spec)).bytes()));

        assertThat(positions(text, BULLET, ROLE, SKILL)).isSorted();
    }

    /** Bug caught: the header lists the links as well as their own section, so every link prints twice. */
    @Test
    void placedLinksPrintOnce() throws IOException {
        Map<String, Object> spec = Map.of("sections", Map.of("main", List.of("summary"), "side", List.of("socials")));

        String text = flowed(TypstFixtures.text(TypstFixtures.adapter().renderPdf(custom(spec)).bytes()));

        assertThat(text.split(LINK, -1)).as("occurrences of the link, plus one").hasSize(2);
    }

    /** Bug caught: the side column's position is ignored or inverted, so it always prints on one side. */
    @ParameterizedTest
    @CsvSource({"left, true", "right, false"})
    void sideColumnPrintsOnTheChosenSide(String position, boolean leftOfMiddle) throws IOException {
        byte[] pdf = TypstFixtures.adapter().renderPdf(custom(twoColumns(position))).bytes();

        float x = PdfLayout.textX(pdf, SKILLS_HEADING.toUpperCase(Locale.ROOT));
        assertThat(x < MIDDLE).isEqualTo(leftOfMiddle);
    }

    /**
     * Bug caught: the tracking cap is raised past what text extraction survives in some bundled
     * face, so an uppercase heading extracts as single letters and an ATS loses the word.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Inter", "Playfair Display", "JetBrains Mono", "Montserrat", "Times New Roman", "Lora"})
    void headingsAtTheTrackingCapStillExtractAsWords(String font) throws IOException {
        ResumeDesign base = ResumeDesigns.danish("classic");
        ResumeDesign.Theme t = base.theme();
        ResumeDesign withFont = ResumeDesigns.withPerson("classic", base.person(),
                new ResumeDesign.Theme(t.color(), t.textColor(), font, t.scale(), t.lineSpacing(), t.sectionSpacing()),
                null);
        ResumeDesign design = ResumeDesigns.withLayoutSpec(withFont,
                Map.of("headings", Map.of("transform", "uppercase", "tracking", CvLayoutSpec.MAX_TRACKING_EM)));

        String text = flowed(TypstFixtures.text(TypstFixtures.adapter().renderPdf(design).bytes()));

        assertThat(text).contains(SKILLS_HEADING.toUpperCase(Locale.ROOT));
    }

    /** Bug caught: the custom layout without a stored spec fails the compile, so the export is a 500. */
    @Test
    void customLayoutWithoutASpecRendersTheDefault() throws IOException {
        RenderedPdf pdf = TypstFixtures.adapter().renderPdf(custom(null));

        assertThat(flowed(TypstFixtures.text(pdf.bytes()))).contains(NAME, ROLE, SKILL);
    }

    private static Map<String, Object> twoColumns(String side) {
        return Map.of(
                "columns", 2,
                "side", Map.of("width", 32, "position", side, "fill", "tint"),
                "header", Map.of("style", "rule", "photo", "none"),
                "sections", Map.of("main", List.of("summary", "experience", "education"),
                        "side", List.of("skills", "languages")),
                "headings", Map.of("transform", "uppercase", "rule", true, "tracking", 0.08),
                "dividers", Map.of("columns", true));
    }

    private static ResumeDesign custom(Map<String, Object> spec) {
        return ResumeDesigns.withLayoutSpec(ResumeDesigns.danish("classic"), spec);
    }

    private static List<Integer> positions(String text, String... markers) {
        List<Integer> found = Arrays.stream(markers).map(text::indexOf).toList();
        assertThat(found).as("every marker is in the text").doesNotContain(-1);
        return found;
    }

    /** The text as a parser reads it across line breaks; narrow columns wrap long lines. */
    private static String flowed(String text) {
        return text.replaceAll("\\s+", " ");
    }
}
