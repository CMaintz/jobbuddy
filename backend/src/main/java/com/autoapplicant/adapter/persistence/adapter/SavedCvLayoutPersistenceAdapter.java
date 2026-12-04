package com.autoapplicant.adapter.persistence.adapter;

import com.autoapplicant.adapter.persistence.entity.SavedCvLayoutEntity;
import com.autoapplicant.adapter.persistence.repository.SavedCvLayoutJpaRepository;
import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.document.design.SavedCvLayout;
import com.autoapplicant.port.out.document.SavedCvLayoutRepositoryPort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SavedCvLayoutPersistenceAdapter implements SavedCvLayoutRepositoryPort {

    private final SavedCvLayoutJpaRepository repo;

    public SavedCvLayoutPersistenceAdapter(SavedCvLayoutJpaRepository repo) {
        this.repo = repo;
    }

    @Override
    public List<SavedCvLayout> findByUserId(UUID userId) {
        return repo.findByUserIdOrderByUpdatedAtDesc(userId).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<SavedCvLayout> findByIdAndUserId(UUID id, UUID userId) {
        return repo.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    public SavedCvLayout save(SavedCvLayout layout) {
        SavedCvLayoutEntity e = layout.id() != null
                ? repo.findByIdAndUserId(layout.id(), layout.userId())
                        .orElseThrow(() -> new NotFoundException("CV layout not found"))
                : new SavedCvLayoutEntity();
        e.setUserId(layout.userId());
        e.setName(layout.name());
        e.setSpec(layout.spec());
        return toDomain(repo.save(e));
    }

    @Override
    @Transactional
    public void deleteByIdAndUserId(UUID id, UUID userId) {
        repo.deleteByIdAndUserId(id, userId);
    }

    private SavedCvLayout toDomain(SavedCvLayoutEntity e) {
        return new SavedCvLayout(e.getId(), e.getUserId(), e.getName(), e.getSpec(),
                e.getCreatedAt(), e.getUpdatedAt());
    }
}
