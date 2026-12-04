package com.autoapplicant.adapter.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeDesigns;
import com.autoapplicant.domain.document.design.ResumeFit;
import com.autoapplicant.usecase.document.ResumeFitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

/** Fitting against the real renderer: the tightened theme it returns really prints on fewer pages. */
class ResumeFitRenderTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Enough jobs that the loose theme runs a page over and tightening wins it back. */
    private static final int EXPERIENCE_REPEATS = 6;
    private static final ResumeDesign.Theme LOOSE = new ResumeDesign.Theme("#18324a", "#1f2937", "Inter", 1.15, 2.0, 40.0);

    /**
     * Bug caught: a ladder step that the layout ignores (a spacing the template does not read), so
     * the loop reports a fit the export never shows.
     */
    @Test
    void theFittedThemePrintsWithinThePageCount() {
        TypstRendererAdapter renderer = TypstFixtures.adapter();
        ResumeDesign design = longCv(EXPERIENCE_REPEATS);
        int loosePages = renderer.renderPdf(design).pageCount();

        ResumeFit fit = new ResumeFitService(renderer).fit(design, loosePages - 1);


        assertThat(fit.fits()).isTrue();
        assertThat(fit.changed()).isTrue();
        assertThat(renderer.renderPdf(design.withTheme(fit.theme())).pageCount()).isLessThan(loosePages);
    }


    /** The fixture CV with its experience repeated, built through JSON so it keeps every field. */
    private static ResumeDesign longCv(int repeats) {
        ObjectNode tree = JSON.valueToTree(ResumeDesigns.danish("classic").withTheme(LOOSE));
        ArrayNode experience = (ArrayNode) tree.get("experience");
        ArrayNode longer = JSON.createArrayNode();
        for (int i = 0; i < repeats; i++) longer.addAll(experience.deepCopy());
        tree.set("experience", longer);
        return JSON.convertValue(tree, ResumeDesign.class);
    }
}
