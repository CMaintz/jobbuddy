package com.autoapplicant.port.out.document;

import com.autoapplicant.domain.document.design.SavedCvLayout;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Saved CV layouts, always read and written as one user's own. */
public interface SavedCvLayoutRepositoryPort {

    /** Her layouts, most recently changed first. */
    List<SavedCvLayout> findByUserId(UUID userId);

    Optional<SavedCvLayout> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Inserts a layout without an id, or updates the one with that id and owner.
     *
     * @throws com.autoapplicant.domain.common.NotFoundException when the id belongs to no layout
     *     of {@code layout.userId()}, including another user's
     */
    SavedCvLayout save(SavedCvLayout layout);

    /** Deletes the layout if it is hers; another user's id deletes nothing. */
    void deleteByIdAndUserId(UUID id, UUID userId);
}
