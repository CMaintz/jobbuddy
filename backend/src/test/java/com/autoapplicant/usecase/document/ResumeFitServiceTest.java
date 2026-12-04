package com.autoapplicant.usecase.document;

import static org.assertj.core.api.Assertions.assertThat;

import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeDesigns;
import com.autoapplicant.domain.document.design.ResumeFit;
import com.autoapplicant.domain.document.structured.StructuredDocument;
import com.autoapplicant.port.out.document.DocumentRendererPort;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

/** Fitting to a page count tightens spacing, then size, by a fixed ladder with a render budget. */
class ResumeFitServiceTest {

    private static final byte[] PDF = {1};

    /**
     * Bug caught: the render budget runs out before every floor is tried, so she is told to cut
     * content when smaller text would have fitted; or the loop renders past its budget.
     */
    @Test
    void reachesEveryFloorWithinItsRenderBudgetBeforeGivingUp() {
        RecordingRenderer renderer = new RecordingRenderer(theme -> 3);

        ResumeFit fit = new ResumeFitService(renderer).fit(design(1.3, 2.2, 48.0), 2);

        assertThat(fit.fits()).isFalse();
        assertThat(fit.pages()).isEqualTo(3);
        assertThat(fit.theme()).isNull();
        assertThat(renderer.rendered).hasSizeLessThanOrEqualTo(ResumeFitService.MAX_RENDERS);
        assertThat(renderer.rendered.get(renderer.rendered.size() - 1)).isEqualTo(new ResumeDesign.Theme(
                "#18324a", "#1f2937", "Inter", ResumeFitService.SCALE_FLOOR, ResumeFitService.LINE_SPACING_FLOOR,
                ResumeFitService.SECTION_SPACING_FLOOR));
    }

    /** Bug caught: the loop ignores its render cap, so one request renders the whole ladder regardless. */
    @Test
    void stopsAtItsRenderCap() {
        RecordingRenderer renderer = new RecordingRenderer(theme -> 3);

        ResumeFit fit = new ResumeFitService(renderer, 3).fit(design(1.3, 2.2, 48.0), 2);

        assertThat(fit.fits()).isFalse();
        assertThat(renderer.rendered).hasSize(3);
    }

    /**
     * Bug caught: tightening runs past a floor into unreadable text, or "tightens" a value she set
     * below the floor herself back up to it.
     */
    @Test
    void neverGoesBelowAFloorNorRaisesAValueAlreadyUnderIt() {
        RecordingRenderer renderer = new RecordingRenderer(theme -> 3);

        new ResumeFitService(renderer).fit(design(1.0, 1.0, 30.0), 2);

        assertThat(renderer.rendered).allSatisfy(theme -> {
            assertThat(theme.sectionSpacing()).isGreaterThanOrEqualTo(ResumeFitService.SECTION_SPACING_FLOOR);
            assertThat(theme.lineSpacing()).isEqualTo(1.0);
            assertThat(theme.scale()).isGreaterThanOrEqualTo(ResumeFitService.SCALE_FLOOR);
        });
        ResumeDesign.Theme tightest = renderer.rendered.get(renderer.rendered.size() - 1);
        assertThat(tightest.sectionSpacing()).isEqualTo(ResumeFitService.SECTION_SPACING_FLOOR);
        assertThat(tightest.scale()).isEqualTo(ResumeFitService.SCALE_FLOOR);
    }

    /** Bug caught: text is shrunk before spacing is, or the loop keeps tightening after a fit. */
    @Test
    void tightensSpacingFirstAndStopsAtTheFirstFit() {
        RecordingRenderer renderer = new RecordingRenderer(
                theme -> theme.sectionSpacing() <= ResumeFitService.SECTION_SPACING_FLOOR ? 2 : 3);

        ResumeFit fit = new ResumeFitService(renderer).fit(design(1.0, 1.5, 20.0), 2);

        assertThat(fit.fits()).isTrue();
        assertThat(fit.changed()).isTrue();
        assertThat(fit.pages()).isEqualTo(2);
        assertThat(fit.theme()).isEqualTo(new ResumeDesign.Theme("#18324a", "#1f2937", "Inter", 1.0, 1.5,
                ResumeFitService.SECTION_SPACING_FLOOR));
        assertThat(renderer.rendered).hasSize(3);
    }

    /** Bug caught: a CV that already fits is tightened anyway. */
    @Test
    void leavesADesignThatAlreadyFitsAsItIs() {
        RecordingRenderer renderer = new RecordingRenderer(theme -> 1);

        ResumeFit fit = new ResumeFitService(renderer).fit(design(1.0, 1.5, 20.0), 2);

        assertThat(fit.fits()).isTrue();
        assertThat(fit.changed()).isFalse();
        assertThat(renderer.rendered).hasSize(1);
    }

    /** Bug caught: tightening a custom CV layout drops its spec, so the fit renders a blank layout. */
    @Test
    void keepsTheCustomLayoutSpecWhileTightening() {
        RecordingRenderer renderer = new RecordingRenderer(theme -> 3);
        Map<String, Object> spec = Map.of("columns", 1);
        ResumeDesign custom = ResumeDesigns.withLayoutSpec(design(1.0, 1.5, 20.0), spec);

        new ResumeFitService(renderer).fit(custom, 2);

        assertThat(renderer.designs).allSatisfy(d -> assertThat(d.layoutSpec()).isEqualTo(spec));
    }

    private static ResumeDesign design(double scale, double lineSpacing, double sectionSpacing) {
        return ResumeDesigns.danish("classic").withTheme(
                new ResumeDesign.Theme("#18324a", "#1f2937", "Inter", scale, lineSpacing, sectionSpacing));
    }

    /** Pages are a function of the theme, so a test states when the CV fits. */
    private static final class RecordingRenderer implements DocumentRendererPort {

        private final ToIntFunction<ResumeDesign.Theme> pages;
        private final List<ResumeDesign.Theme> rendered = new ArrayList<>();
        private final List<ResumeDesign> designs = new ArrayList<>();

        RecordingRenderer(ToIntFunction<ResumeDesign.Theme> pages) {
            this.pages = pages;
        }

        @Override
        public RenderedPdf renderPdf(ResumeDesign design) {
            rendered.add(design.theme());
            designs.add(design);
            return new RenderedPdf(PDF, pages.applyAsInt(design.theme()));
        }

        @Override
        public RenderedPdf renderPdf(StructuredDocument document) {
            throw new UnsupportedOperationException("fitting renders only builder designs");
        }

        @Override
        public List<byte[]> renderSvgPages(StructuredDocument document) {
            throw new UnsupportedOperationException("fitting counts PDF pages");
        }

        @Override
        public List<byte[]> renderSvgPages(ResumeDesign design) {
            throw new UnsupportedOperationException("fitting counts PDF pages");
        }
    }
}
