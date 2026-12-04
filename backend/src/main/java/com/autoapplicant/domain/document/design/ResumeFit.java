package com.autoapplicant.domain.document.design;

/**
 * The outcome of fitting a builder CV to a page count.
 *
 * @param fits whether a tried theme reached the page count
 * @param changed whether that theme differs from the one sent; false when the CV already fit
 * @param pages pages of the fitting render, or of the tightest one tried when nothing fit
 * @param theme the theme that fits, every value explicit; null when nothing fit
 */
public record ResumeFit(boolean fits, boolean changed, int pages, ResumeDesign.Theme theme) {

    public static ResumeFit fitting(ResumeDesign.Theme theme, boolean changed, int pages) {
        return new ResumeFit(true, changed, pages, theme);
    }

    public static ResumeFit tooLong(int pages) {
        return new ResumeFit(false, false, pages, null);
    }
}
