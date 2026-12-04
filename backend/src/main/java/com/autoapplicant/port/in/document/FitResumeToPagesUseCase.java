package com.autoapplicant.port.in.document;

import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeFit;

public interface FitResumeToPagesUseCase {

    /**
     * Tightens section spacing, then line spacing, then text size, re-rendering after each step
     * until the CV has at most {@code maxPages} pages. Bounded in renders and never below the
     * readability floors, so a CV can come back as not fitting.
     *
     * @throws IllegalArgumentException {@code maxPages} is outside 1 to 3
     * @throws com.autoapplicant.port.out.document.DocumentRenderException a render failed, or
     *     every renderer stayed busy
     */
    ResumeFit fit(ResumeDesign design, int maxPages);
}
