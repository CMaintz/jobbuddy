package com.autoapplicant.adapter.web.controller;

import com.autoapplicant.adapter.security.SecurityContextHelper;
import com.autoapplicant.domain.document.design.SavedCvLayout;
import com.autoapplicant.port.in.document.ManageSavedCvLayoutsUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cv-layouts")
@Tag(name = "Saved CV layouts")
public class SavedCvLayoutController {

    private final ManageSavedCvLayoutsUseCase useCase;
    private final SecurityContextHelper secCtx;

    public SavedCvLayoutController(ManageSavedCvLayoutsUseCase useCase, SecurityContextHelper secCtx) {
        this.useCase = useCase;
        this.secCtx = secCtx;
    }

    /**
     * @param spec null when {@code usable} is false
     * @param usable false when the stored spec no longer validates; it cannot be picked then
     */
    public record SavedCvLayoutResponse(UUID id, String name, Map<String, Object> spec, boolean usable,
                                        Instant createdAt, Instant updatedAt) {
        static SavedCvLayoutResponse of(SavedCvLayout l, boolean usable) {
            return new SavedCvLayoutResponse(l.id(), l.name(), l.spec(), usable, l.createdAt(), l.updatedAt());
        }
    }

    /** On update, a null field keeps what is stored. */
    public record SavedCvLayoutRequest(String name, Map<String, Object> spec) {}

    @Operation(summary = "List the user's saved CV layouts")
    @GetMapping
    public List<SavedCvLayoutResponse> list() {
        return useCase.list(secCtx.getCurrentUserId()).stream()
                .map(l -> SavedCvLayoutResponse.of(l.layout(), l.usable()))
                .toList();
    }

    @Operation(summary = "Save a CV layout under a name")
    @PostMapping
    public ResponseEntity<SavedCvLayoutResponse> create(@RequestBody SavedCvLayoutRequest req) {
        SavedCvLayout saved = useCase.create(secCtx.getCurrentUserId(), req.name(), req.spec());
        return ResponseEntity.created(URI.create("/api/v1/cv-layouts/" + saved.id()))
                .body(SavedCvLayoutResponse.of(saved, true));
    }

    @Operation(summary = "Rename a saved CV layout or replace its spec")
    @PatchMapping("/{id}")
    public SavedCvLayoutResponse update(@PathVariable UUID id, @RequestBody SavedCvLayoutRequest req) {
        ManageSavedCvLayoutsUseCase.Listed saved = useCase.update(secCtx.getCurrentUserId(), id, req.name(), req.spec());
        return SavedCvLayoutResponse.of(saved.layout(), saved.usable());
    }

    @Operation(summary = "Delete a saved CV layout; drafts using it keep their copy of the spec")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        useCase.delete(secCtx.getCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }
}
