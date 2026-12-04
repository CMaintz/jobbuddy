package com.autoapplicant.domain.document.design;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A CV layout she saved under a name. Picking it copies {@code spec} onto the draft, so the
 * draft keeps rendering the same way after this layout is renamed, changed or deleted.
 *
 * @param spec the layout as stored; untrusted until {@link CvLayoutSpec#parse} has checked it
 */
public record SavedCvLayout(
        UUID id,
        UUID userId,
        String name,
        Map<String, Object> spec,
        Instant createdAt,
        Instant updatedAt) {}
