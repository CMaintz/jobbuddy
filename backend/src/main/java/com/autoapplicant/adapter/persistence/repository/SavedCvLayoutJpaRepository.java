package com.autoapplicant.adapter.persistence.repository;

import com.autoapplicant.adapter.persistence.entity.SavedCvLayoutEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SavedCvLayoutJpaRepository extends JpaRepository<SavedCvLayoutEntity, UUID> {
    List<SavedCvLayoutEntity> findByUserIdOrderByUpdatedAtDesc(UUID userId);
    Optional<SavedCvLayoutEntity> findByIdAndUserId(UUID id, UUID userId);
    void deleteByIdAndUserId(UUID id, UUID userId);
}
