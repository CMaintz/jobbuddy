package com.autoapplicant.adapter.web.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * @param request the layout she wants, or the change to it, in her words
 * @param current the layout spec she is refining; null to start a new one
 */
public record CvLayoutBuildRequest(
        @NotBlank @Size(max = 500) String request,
        Map<String, Object> current
) {}
