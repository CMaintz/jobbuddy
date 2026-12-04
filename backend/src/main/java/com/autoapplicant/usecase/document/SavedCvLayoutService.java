package com.autoapplicant.usecase.document;

import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.document.design.CvLayoutSpec;
import com.autoapplicant.domain.document.design.SavedCvLayout;
import com.autoapplicant.port.in.document.ManageSavedCvLayoutsUseCase;
import com.autoapplicant.port.out.document.SavedCvLayoutRepositoryPort;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class SavedCvLayoutService implements ManageSavedCvLayoutsUseCase {

    private static final Logger log = LoggerFactory.getLogger(SavedCvLayoutService.class);

    /** Matches the column's CHECK, so a long name is a 400 here rather than a constraint error. */
    static final int MAX_NAME_LENGTH = 80;

    private final SavedCvLayoutRepositoryPort repo;

    public SavedCvLayoutService(SavedCvLayoutRepositoryPort repo) {
        this.repo = repo;
    }

    /**
     * Re-validates every stored spec: the vocabulary can tighten after a row was written, and the
     * picker copies whatever spec it is given onto her draft. A row that fails is still listed so
     * she can rename or delete it, but without its spec.
     */
    @Override
    public List<Listed> list(UUID userId) {
        return repo.findByUserId(userId).stream().map(SavedCvLayoutService::checked).toList();
    }

    private static Listed checked(SavedCvLayout layout) {
        try {
            validSpec(layout.spec());
            return new Listed(layout, true);
        } catch (IllegalArgumentException e) {
            log.warn("Saved CV layout {} no longer validates: {}", layout.id(), e.getMessage());
            return new Listed(new SavedCvLayout(layout.id(), layout.userId(), layout.name(), null,
                    layout.createdAt(), layout.updatedAt()), false);
        }
    }

    @Override
    public SavedCvLayout create(UUID userId, String name, Map<String, Object> spec) {
        return repo.save(new SavedCvLayout(null, userId, validName(name), validSpec(spec), null, null));
    }

    @Override
    public Listed update(UUID userId, UUID id, String name, Map<String, Object> spec) {
        SavedCvLayout existing = repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new NotFoundException("CV layout not found"));
        return checked(repo.save(new SavedCvLayout(id, userId,
                name != null ? validName(name) : existing.name(),
                spec != null ? validSpec(spec) : existing.spec(), null, null)));
    }

    @Override
    public void delete(UUID userId, UUID id) {
        repo.deleteByIdAndUserId(id, userId);
    }

    private static String validName(String name) {
        String trimmed = name != null ? name.strip() : "";
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("A CV layout name has 1 to " + MAX_NAME_LENGTH + " characters");
        }
        return trimmed;
    }

    /**
     * Null is refused even though {@link CvLayoutSpec#parse} reads it as the default layout: a
     * save that lost its spec on the way would otherwise store an empty layout under her name.
     */
    private static Map<String, Object> validSpec(Map<String, Object> spec) {
        if (spec == null) throw new IllegalArgumentException("A saved CV layout needs a spec");
        CvLayoutSpec.parse(spec);
        return spec;
    }
}
