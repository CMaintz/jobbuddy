package com.autoapplicant.port.in.document;

import com.autoapplicant.domain.document.design.SavedCvLayout;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ManageSavedCvLayoutsUseCase {

    /**
     * A saved layout as the picker may use it.
     *
     * @param usable false when the stored spec no longer passes validation; {@code layout.spec()}
     *     is then null, so it can be renamed or deleted but never rendered
     */
    record Listed(SavedCvLayout layout, boolean usable) {}

    /** Her saved layouts, most recently changed first, each re-validated. */
    List<Listed> list(UUID userId);

    /**
     * @throws IllegalArgumentException when the name is blank or longer than 80 characters, or the
     *     spec is outside the CV layout vocabulary
     */
    SavedCvLayout create(UUID userId, String name, Map<String, Object> spec);

    /**
     * Renames the layout, replaces its spec, or both; a null argument keeps what is stored. Drafts
     * that already use the layout keep their own copy of the old spec. Renaming a layout whose
     * stored spec no longer validates leaves it unusable, as {@link #list} reports it.
     *
     * @throws IllegalArgumentException as for {@link #create}
     * @throws com.autoapplicant.domain.common.NotFoundException when it is not her layout
     */
    Listed update(UUID userId, UUID id, String name, Map<String, Object> spec);

    /** Deletes her layout; drafts using it keep rendering from their own copy of the spec. */
    void delete(UUID userId, UUID id);
}
