package com.autoapplicant.domain.document.structured;

import java.util.List;

public record StructuredDocumentSection(
        String id,
        String type,
        String heading,
        String body,
        List<StructuredDocumentItem> items
) {
    /** The {@code type} for user-authored custom sections (shared across build, assemble, render). */
    public static final String TYPE_CUSTOM = "custom";

    /**
     * This section as the AI may see it: heading and body scrubbed, every item's links removed
     * (see {@link StructuredDocumentItem#forAi(IdentityScrubber)}).
     */
    public StructuredDocumentSection forAi(IdentityScrubber scrubber) {
        return new StructuredDocumentSection(id, type, scrubber.scrub(heading), scrubber.scrub(body),
                StructuredDocumentItem.forAi(items, scrubber));
    }
}
