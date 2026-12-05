package com.autoapplicant.port.in.document;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

public interface BuildCvLayoutUseCase {

    /**
     * Turns a layout described in her words into a {@link
     * com.autoapplicant.domain.document.design.CvLayoutSpec} spec, or changes {@code current} as
     * she asks. Nothing is saved; the client previews the spec and she decides.
     *
     * @param current the spec she is refining, or null for a new layout; must itself be valid
     * @return the whole new spec, already validated, as the map the draft and the saved layouts
     *     store. It carries a palette only when she asked for colours or {@code current} had one.
     *     Fails with {@link IllegalArgumentException} when {@code current} is invalid, and with
     *     {@link com.autoapplicant.domain.document.design.CvLayoutRejectedException} when the model
     *     returns nothing usable.
     */
    CompletableFuture<Map<String, Object>> build(String request, Map<String, Object> current);
}
