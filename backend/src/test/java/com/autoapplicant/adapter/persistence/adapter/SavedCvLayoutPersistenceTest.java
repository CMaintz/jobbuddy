package com.autoapplicant.adapter.persistence.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.adapter.persistence.PostgresIntegrationTest;
import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.document.design.CvLayoutSpec;
import com.autoapplicant.domain.document.design.SavedCvLayout;
import com.autoapplicant.port.in.document.ManageSavedCvLayoutsUseCase.Listed;
import com.autoapplicant.usecase.document.SavedCvLayoutService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Saved layouts are reached by id from the browser, so a guessed id of another user's layout has
 * to behave exactly like a missing one: nothing to read, rename, re-spec or delete.
 */
@Import({SavedCvLayoutPersistenceAdapter.class, SavedCvLayoutService.class})
class SavedCvLayoutPersistenceTest extends PostgresIntegrationTest {

    private static final Map<String, Object> SIDEBAR_LEFT = Map.of(
            "columns", 2,
            "side", Map.of("width", 32.5, "position", "left", "fill", "solid"),
            "sections", Map.of("main", List.of("summary", "experience"), "side", List.of("skills")),
            "headings", Map.of("tracking", 0.05));

    @Autowired SavedCvLayoutPersistenceAdapter adapter;
    @Autowired SavedCvLayoutService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    UUID owner;
    UUID stranger;
    SavedCvLayout layout;

    @BeforeEach
    void setUp() {
        owner = insertUser();
        stranger = insertUser();
        layout = service.create(owner, "Sidebar left", SIDEBAR_LEFT);
        // Every read below has to come from jsonb, not the entity still cached from the save.
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void another_user_cannot_read_it() {
        assertThat(adapter.findByIdAndUserId(layout.id(), stranger)).isEmpty();
        assertThat(service.list(stranger)).isEmpty();
    }

    @Test
    void another_user_cannot_rename_or_respec_it() {
        assertThatThrownBy(() -> service.update(stranger, layout.id(), "Taken", Map.of("columns", 1)))
                .isInstanceOf(NotFoundException.class);

        SavedCvLayout stored = adapter.findByIdAndUserId(layout.id(), owner).orElseThrow();
        assertThat(stored.name()).isEqualTo("Sidebar left");
        assertThat(stored.userId()).isEqualTo(owner);
        assertThat(stored.spec()).containsEntry("columns", 2);
    }

    @Test
    void saving_with_another_users_id_does_not_take_the_row_over() {
        // The port's own guard, for any caller that skips the service's lookup.
        assertThatThrownBy(() -> adapter.save(
                new SavedCvLayout(layout.id(), stranger, "Taken", Map.of("columns", 1), null, null)))
                .isInstanceOf(NotFoundException.class);

        SavedCvLayout stored = adapter.findByIdAndUserId(layout.id(), owner).orElseThrow();
        assertThat(stored.name()).isEqualTo("Sidebar left");
    }

    @Test
    void another_user_cannot_delete_it() {
        service.delete(stranger, layout.id());

        assertThat(adapter.findByIdAndUserId(layout.id(), owner)).isPresent();
    }

    @Test
    void the_owner_renames_without_losing_the_spec() {
        service.update(owner, layout.id(), "Two columns", null);
        entityManager.flush();
        entityManager.clear();

        SavedCvLayout stored = adapter.findByIdAndUserId(layout.id(), owner).orElseThrow();
        assertThat(stored.name()).isEqualTo("Two columns");
        assertThat(stored.spec()).isEqualTo(service.list(owner).get(0).layout().spec());
        assertThat(stored.spec()).containsKey("side");
    }

    @Test
    void a_spec_read_back_from_jsonb_still_parses_to_the_same_layout() {
        // jsonb hands numbers back as other Java types than were written (32.5 vs 32, Integer vs
        // Long); the parser has to accept what the round trip produces, or every saved layout is
        // unusable the moment it is loaded.
        Listed listed = service.list(owner).get(0);

        assertThat(listed.usable()).isTrue();
        assertThat(CvLayoutSpec.parse(listed.layout().spec())).isEqualTo(CvLayoutSpec.parse(SIDEBAR_LEFT));
    }

    @Test
    void a_stored_spec_that_no_longer_validates_is_listed_without_it() {
        // Written around the service, as a row from before a vocabulary change would be.
        UUID stale = UUID.randomUUID();
        jdbc.update("INSERT INTO saved_cv_layouts (id, user_id, name, spec) VALUES (?, ?, 'Old', ?::jsonb)",
                stale, owner, "{\"columns\": 3, \"wallpaper\": \"stripes\"}");

        Listed listed = service.list(owner).stream()
                .filter(l -> l.layout().id().equals(stale)).findFirst().orElseThrow();

        assertThat(listed.usable()).isFalse();
        assertThat(listed.layout().spec()).isNull();
        assertThat(listed.layout().name()).isEqualTo("Old");
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, email) VALUES (?, ?)", id, id + "@example.com");
        return id;
    }
}
