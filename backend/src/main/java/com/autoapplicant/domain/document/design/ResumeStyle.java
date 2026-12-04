package com.autoapplicant.domain.document.design;

import java.util.List;
import java.util.Map;

/**
 * The look of a builder CV without its content: theme, per-section styles and section order. It
 * carries no name or contact detail, so it is what a style request sends to the model.
 *
 * <p>As a patch every field is optional and null means unchanged, down to each field of a theme or
 * section style. Lists replace whole: {@code hidden} is the complete new hidden list.
 *
 * @param mainOrder main-column section ids in order
 * @param sideOrder side-column section ids in order
 * @param hidden section ids switched off
 */
public record ResumeStyle(
        ResumeDesign.Theme theme,
        Map<String, ResumeDesign.SectionStyle> sectionStyles,
        List<String> mainOrder,
        List<String> sideOrder,
        List<String> hidden) {}
