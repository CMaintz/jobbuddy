package com.autoapplicant.usecase.document;

import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeFit;
import com.autoapplicant.domain.document.design.ResumeStyleRules;
import com.autoapplicant.port.in.document.FitResumeToPagesUseCase;
import com.autoapplicant.port.out.document.DocumentRendererPort;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Fits a builder CV to a page count without a model: a fixed ladder of tighter themes, each
 * rendered for real until one fits. Every render takes a renderer slot like any export, so one
 * fit request is a handful of sequential renders, never a burst.
 */
@Service
public class ResumeFitService implements FitResumeToPagesUseCase {

    /**
     * The renders one request may make, the unchanged design included. The ladder is at most this
     * long (start, two spacing steps, one line step, two size steps), so the cap is a guard, never
     * what stops a CV short of its floors.
     */
    static final int MAX_RENDERS = 6;
    static final int MAX_PAGES = 3;

    // Readability floors. Section spacing goes to the builder's minimum; line spacing and text
    // size stop above theirs, because below these a CV reads as crammed rather than tight.
    static final double SECTION_SPACING_FLOOR = ResumeStyleRules.SECTION_SPACING.min();
    static final double LINE_SPACING_FLOOR = 1.2;
    static final double SCALE_FLOOR = 0.85;

    // What the renderer uses for a value the design leaves out (TypstResumeData), so a fitted
    // theme spells out the values that were rendered.
    private static final double DEFAULT_SCALE = 1.0;
    private static final double DEFAULT_LINE_SPACING = 1.5;
    private static final double DEFAULT_SECTION_SPACING = 20;

    /** The builder's spacing slider steps by this, so a fitted value is one it can show. */
    private static final double SECTION_SPACING_STEP = 2;
    /** A quotient that lands just under a whole step would otherwise floor a step too far. */
    private static final double STEP_SLACK = 1e-9;
    /** Rounds off the binary noise of step * n. */
    private static final double HUNDREDTHS = 100.0;

    private final DocumentRendererPort renderer;
    private final int maxRenders;

    @Autowired
    public ResumeFitService(DocumentRendererPort renderer) {
        this(renderer, MAX_RENDERS);
    }

    /** With another cap; the real ladder never outruns the default one, so only a test can show it binds. */
    ResumeFitService(DocumentRendererPort renderer, int maxRenders) {
        this.renderer = renderer;
        this.maxRenders = maxRenders;
    }

    @Override
    public ResumeFit fit(ResumeDesign design, int maxPages) {
        if (maxPages < 1 || maxPages > MAX_PAGES) {
            throw new IllegalArgumentException("Pages must be between 1 and " + MAX_PAGES);
        }
        List<ResumeDesign.Theme> ladder = ladder(explicit(design.theme()));
        int pages = 0;
        for (int i = 0; i < ladder.size() && i < maxRenders; i++) {
            pages = renderer.renderPdf(design.withTheme(ladder.get(i))).pageCount();
            if (pages <= maxPages) return ResumeFit.fitting(ladder.get(i), i > 0, pages);
        }
        return ResumeFit.tooLong(pages);
    }

    /**
     * The start theme, then each step tighter than the one before: section spacing halfway to its
     * floor and then at it, line spacing at its floor, then text size one level down and then at
     * its floor. A value
     * already under its floor stays where she put it, and a step that changes nothing is dropped.
     */
    static List<ResumeDesign.Theme> ladder(ResumeDesign.Theme start) {
        List<ResumeDesign.Theme> steps = new ArrayList<>(List.of(start));
        for (Knob knob : knobs(start)) {
            for (double value : knob.values()) addIfTighter(steps, knob.set().apply(last(steps), value));
        }
        return steps;
    }

    /** One theme value the ladder turns, and the values it turns it to, tightest last. */
    private record Knob(List<Double> values, BiFunction<ResumeDesign.Theme, Double, ResumeDesign.Theme> set) {}

    /** In the order they are turned: spacing costs the least readability, text size the most. */
    private static List<Knob> knobs(ResumeDesign.Theme start) {
        return List.of(
                new Knob(towardFloor(start.sectionSpacing(), SECTION_SPACING_FLOOR, SECTION_SPACING_STEP),
                        ResumeFitService::sectionSpacing),
                new Knob(List.of(Math.min(start.lineSpacing(), LINE_SPACING_FLOOR)), ResumeFitService::lineSpacing),
                new Knob(smallerLevels(start.scale()), ResumeFitService::scale));
    }

    private static List<Double> towardFloor(double from, double floor, double step) {
        double reachable = Math.min(from, floor);
        return List.of(halfway(from, reachable, step), reachable);
    }

    /** One level down, then the floor; levels between are skipped to keep the ladder in its cap. */
    private static List<Double> smallerLevels(double scale) {
        List<Double> smaller = ResumeStyleRules.SCALE_LEVELS.reversed().stream()
                .filter(level -> level < scale && level >= SCALE_FLOOR)
                .toList();
        return smaller.isEmpty() ? smaller : List.of(smaller.get(0), smaller.get(smaller.size() - 1));
    }

    private static ResumeDesign.Theme explicit(ResumeDesign.Theme theme) {
        ResumeDesign.Theme t = theme != null ? theme : new ResumeDesign.Theme(null, null, null, null, null, null);
        return new ResumeDesign.Theme(t.color(), t.textColor(), t.font(),
                orDefault(t.scale(), DEFAULT_SCALE),
                orDefault(t.lineSpacing(), DEFAULT_LINE_SPACING),
                orDefault(t.sectionSpacing(), DEFAULT_SECTION_SPACING));
    }

    private static void addIfTighter(List<ResumeDesign.Theme> steps, ResumeDesign.Theme next) {
        if (!next.equals(last(steps))) steps.add(next);
    }

    private static ResumeDesign.Theme last(List<ResumeDesign.Theme> steps) {
        return steps.get(steps.size() - 1);
    }

    private static ResumeDesign.Theme sectionSpacing(ResumeDesign.Theme t, double value) {
        return new ResumeDesign.Theme(t.color(), t.textColor(), t.font(), t.scale(), t.lineSpacing(), value);
    }

    private static ResumeDesign.Theme lineSpacing(ResumeDesign.Theme t, double value) {
        return new ResumeDesign.Theme(t.color(), t.textColor(), t.font(), t.scale(), value, t.sectionSpacing());
    }

    private static ResumeDesign.Theme scale(ResumeDesign.Theme t, double value) {
        return new ResumeDesign.Theme(t.color(), t.textColor(), t.font(), value, t.lineSpacing(), t.sectionSpacing());
    }

    /**
     * Halfway from {@code from} down to {@code floor}, rounded down onto the slider's step. Held at
     * the floor: a value she set off the step would otherwise round below it, and the next step
     * (the floor itself) would then loosen it again.
     */
    private static double halfway(double from, double floor, double step) {
        double onStep = Math.floor((from + floor) / 2 / step + STEP_SLACK) * step;
        return Math.max(floor, Math.round(onStep * HUNDREDTHS) / HUNDREDTHS);
    }

    private static double orDefault(Double value, double fallback) {
        return value != null && !value.isNaN() ? value : fallback;
    }
}
