package com.autoapplicant.adapter.web.dto.pdf;

import com.autoapplicant.domain.document.design.ResumeDesign;
import jakarta.validation.constraints.NotNull;

/** @param pages the most pages the CV may have */
public record FitResumeRequest(@NotNull ResumeDesign design, int pages) {}
