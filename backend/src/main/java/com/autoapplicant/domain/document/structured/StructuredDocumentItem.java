package com.autoapplicant.domain.document.structured;

import java.util.List;

public record StructuredDocumentItem(
        String sourceId,
        String title,
        String subtitle,
        String location,
        String dateRange,
        String description,
        List<String> bullets,
        List<String> technologies,
        List<String> links,
        List<String> skills,
        /** Grouping label for skill items (e.g. "Languages", "Frameworks"); null for other item types. */
        String category
) {
    /**
     * This item as the AI provider may see it: links removed, and contact details scrubbed from
     * its prose. Links are structured URLs (a project's github.com/handle/repo, a credential page)
     * that identify the user; the assembler re-attaches them from source after the call. The id,
     * date range, technologies, skills and category are left alone, because the assembler matches
     * the model's answer against them exactly.
     */
    public StructuredDocumentItem forAi(IdentityScrubber scrubber) {
        return new StructuredDocumentItem(sourceId, scrubber.scrub(title), scrubber.scrub(subtitle),
                scrubber.scrub(location), dateRange, scrubber.scrub(description),
                scrubber.scrub(bullets), technologies, List.of(), skills, category);
    }

    /** Every item of {@code items} as the AI may see it; a null list stays null. */
    public static List<StructuredDocumentItem> forAi(List<StructuredDocumentItem> items,
                                                            IdentityScrubber scrubber) {
        return items == null ? null : items.stream().map(item -> item.forAi(scrubber)).toList();
    }
}
