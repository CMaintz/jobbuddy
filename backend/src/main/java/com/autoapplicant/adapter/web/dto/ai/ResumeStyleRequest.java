package com.autoapplicant.adapter.web.dto.ai;

import com.autoapplicant.domain.document.design.ResumeStyle;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param request what she wants, in her words; a sentence or two, not a document
 * @param current the CV's style now, which the patch is checked against
 */
public record ResumeStyleRequest(
        @NotBlank @Size(max = 500) String request,
        @NotNull ResumeStyle current
) {}
