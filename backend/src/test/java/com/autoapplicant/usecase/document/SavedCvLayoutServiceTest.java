package com.autoapplicant.usecase.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.document.design.SavedCvLayout;
import com.autoapplicant.port.out.document.SavedCvLayoutRepositoryPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A spec outside the vocabulary is refused before it is stored, on create and on update alike. */
class SavedCvLayoutServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final Map<String, Object> VALID = Map.of("columns", 1);
    private static final Map<String, Object> INVALID = Map.of("columns", 2, "side", Map.of("width", 80));

    private final InMemoryLayouts repo = new InMemoryLayouts();
    private final SavedCvLayoutService service = new SavedCvLayoutService(repo);

    @Test
    void an_invalid_spec_is_not_saved() {
        assertThatThrownBy(() -> service.create(USER, "Wide sidebar", INVALID))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(repo.findByUserId(USER)).isEmpty();
    }

    @Test
    void an_invalid_spec_does_not_replace_a_valid_one() {
        SavedCvLayout saved = service.create(USER, "Single column", VALID);

        assertThatThrownBy(() -> service.update(USER, saved.id(), null, INVALID))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(repo.findByIdAndUserId(saved.id(), USER).orElseThrow().spec()).isEqualTo(VALID);
    }

    @Test
    void a_missing_spec_is_refused_rather_than_saved_as_the_default() {
        // A save with the spec lost on the way would otherwise store an empty layout under her name.
        assertThatThrownBy(() -> service.create(USER, "Empty", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_blank_name_is_refused() {
        assertThatThrownBy(() -> service.create(USER, "   ", VALID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static final class InMemoryLayouts implements SavedCvLayoutRepositoryPort {
        private final Map<UUID, SavedCvLayout> rows = new LinkedHashMap<>();

        @Override
        public List<SavedCvLayout> findByUserId(UUID userId) {
            return new ArrayList<>(rows.values().stream().filter(l -> l.userId().equals(userId)).toList());
        }

        @Override
        public Optional<SavedCvLayout> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(rows.get(id)).filter(l -> l.userId().equals(userId));
        }

        @Override
        public SavedCvLayout save(SavedCvLayout layout) {
            if (layout.id() != null && findByIdAndUserId(layout.id(), layout.userId()).isEmpty()) {
                throw new NotFoundException("CV layout not found");
            }
            UUID id = layout.id() != null ? layout.id() : UUID.randomUUID();
            SavedCvLayout stored = new SavedCvLayout(id, layout.userId(), layout.name(), layout.spec(),
                    Instant.EPOCH, Instant.EPOCH);
            rows.put(id, stored);
            return stored;
        }

        @Override
        public void deleteByIdAndUserId(UUID id, UUID userId) {
            findByIdAndUserId(id, userId).ifPresent(l -> rows.remove(id));
        }
    }
}
