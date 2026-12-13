package com.autoapplicant.domain.document.structured;

import java.util.List;

public record CareerProfileForAi(
        String headline,
        String profile,
        List<String> skills,
        List<String> technologies,
        List<String> languages,
        List<String> spokenLanguages,
        /** Leisure interests, rendered verbatim on the CV rather than tailored. */
        List<String> interests,
        List<StructuredDocumentItem> experience,
        List<StructuredDocumentItem> projects,
        List<StructuredDocumentItem> education,
        List<StructuredDocumentItem> certifications,
        List<String> strengths,
        /**
         * Concrete proof points from the story bank — what the candidate did and what changed —
         * each prefixed with the skill it evidences. These are what the letter's proof rules cite;
         * without them the model can only assert. Identity-free: work, never who.
         */
        List<String> proofPoints,
        /** Declared target role-archetypes to frame generation toward. Identity-free. */
        List<String> targetArchetypes,
        /** One-line statement of the ideal next role / direction. */
        String northStar,
        /** Positioning narrative distinct from the CV summary. */
        String narrative,
        /** Self-declared career stage (e.g. NEW_GRAD, SENIOR) driving stage-appropriate framing. */
        String careerStage,
        /** Skill name → category (e.g. "Java" → "Languages"), so the CV can group skills. */
        java.util.Map<String, String> skillCategories,
        /**
         * Notice period and/or earliest start date, pre-rendered as one line
         * ("Notice period: 3 måneder; available from 1 Sep 2026"). Null when the user stated
         * neither. Identity-free — it says when, never who.
         */
        String availability,
        /** User-authored custom sections (e.g. Publications); each item is id-anchored for tailoring. */
        List<StructuredDocumentSection> customSections
) {
    /**
     * The payload sent to the AI provider when the owner's own contact details are not at hand:
     * see {@link #forAi(IdentityScrubber)} with {@link IdentityScrubber#GENERIC}.
     */
    public CareerProfileForAi forAi() {
        return forAi(IdentityScrubber.GENERIC);
    }

    /**
     * The payload actually sent to the AI provider: this profile with every item link removed and
     * the contact details {@code scrubber} recognises taken out of its prose. The full record is
     * still used server-side to assemble the document, which is where the links come back.
     *
     * <p>Skill names, technologies, languages and categories pass through untouched: the
     * assembler validates the model's choices against the source by exact name, so an altered
     * name would silently drop the skill.
     */
    public CareerProfileForAi forAi(IdentityScrubber scrubber) {
        return new CareerProfileForAi(scrubber.scrub(headline), scrubber.scrub(profile), skills,
                technologies, languages, spokenLanguages, scrubber.scrub(interests),
                StructuredDocumentItem.forAi(experience, scrubber),
                StructuredDocumentItem.forAi(projects, scrubber),
                StructuredDocumentItem.forAi(education, scrubber),
                StructuredDocumentItem.forAi(certifications, scrubber),
                scrubber.scrub(strengths), scrubber.scrub(proofPoints), targetArchetypes,
                scrubber.scrub(northStar), scrubber.scrub(narrative), careerStage,
                skillCategories, scrubber.scrub(availability),
                customSections == null ? null
                        : customSections.stream().map(s -> s.forAi(scrubber)).toList());
    }
}
