package com.autoapplicant.adapter.web.controller;

import com.autoapplicant.adapter.web.dto.ai.CvLayoutBuildRequest;
import com.autoapplicant.adapter.web.dto.ai.ResumeStyleRequest;
import com.autoapplicant.adapter.web.dto.pdf.FitResumeRequest;
import com.autoapplicant.domain.document.design.ResumeFit;
import com.autoapplicant.domain.document.design.ResumeStyle;
import com.autoapplicant.port.in.document.BuildCvLayoutUseCase;
import com.autoapplicant.port.in.document.FitResumeToPagesUseCase;
import com.autoapplicant.port.in.document.ProposeResumeStyleUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * The resume builder's design assists: a style change asked for in words, a CV layout described
 * in words, and fitting the CV to a page count. All only propose; the builder previews the result
 * and saves nothing until she accepts. The two model calls sit under {@code /ai} so they share the
 * AI request budget; fitting makes no model call, so it sits with the other renders.
 */
@RestController
@Tag(name = "Resume builder design")
public class ResumeStyleController {

    private final ProposeResumeStyleUseCase proposeStyle;
    private final FitResumeToPagesUseCase fitToPages;
    private final BuildCvLayoutUseCase buildLayout;
    private final long requestTimeoutMillis;

    public ResumeStyleController(ProposeResumeStyleUseCase proposeStyle, FitResumeToPagesUseCase fitToPages,
                                 BuildCvLayoutUseCase buildLayout,
                                 @Value("${app.ai.request-timeout-seconds:1080}") long requestTimeoutSeconds) {
        this.proposeStyle = proposeStyle;
        this.fitToPages = fitToPages;
        this.buildLayout = buildLayout;
        this.requestTimeoutMillis = requestTimeoutSeconds * 1000L;
    }

    @Operation(summary = "Propose a change to a resume-builder design from a request in words")
    @ApiResponses(@ApiResponse(responseCode = "422",
            description = "The request changes no setting (code STYLE_EMPTY) or the reply was invalid (STYLE_INVALID)"))
    @PostMapping("/api/v1/ai/resume-style")
    public DeferredResult<ResponseEntity<ResumeStyle>> proposeStyle(@Valid @RequestBody ResumeStyleRequest req) {
        return deferred(proposeStyle.propose(req.request(), req.current()),
                "The style request timed out. Please try again.");
    }

    @Operation(summary = "Build a CV layout spec from a description in words, or change the current one")
    @ApiResponses({
            @ApiResponse(responseCode = "400", description = "The current spec is not a valid CV layout"),
            @ApiResponse(responseCode = "422",
                    description = "The request names no layout change (code LAYOUT_EMPTY) or the model's "
                            + "reply stayed invalid after a retry (LAYOUT_INVALID)")
    })
    @PostMapping("/api/v1/ai/cv-layout")
    public DeferredResult<ResponseEntity<Map<String, Object>>> buildLayout(
            @Valid @RequestBody CvLayoutBuildRequest req) {
        return deferred(buildLayout.build(req.request(), req.current()),
                "The layout request timed out. Please try again.");
    }

    private <T> DeferredResult<ResponseEntity<T>> deferred(CompletableFuture<T> future, String timeoutMessage) {
        DeferredResult<ResponseEntity<T>> result = new DeferredResult<>(requestTimeoutMillis);
        result.onTimeout(() -> result.setErrorResult(ResponseEntity.status(504).body(timeoutMessage)));
        future.thenAccept(value -> result.setResult(ResponseEntity.ok(value)))
                .exceptionally(e -> {
                    // Unwrapped so the exception handlers see the rejection, not CompletionException.
                    result.setErrorResult(e instanceof CompletionException && e.getCause() != null ? e.getCause() : e);
                    return null;
                });
        return result;
    }

    @Operation(summary = "Tighten a resume-builder design's spacing and size until it fits a page count")
    @ApiResponses({
            @ApiResponse(responseCode = "400", description = "Pages outside 1 to 3"),
            @ApiResponse(responseCode = "429", description = "Every renderer stayed busy (code RENDERER_BUSY)")
    })
    @PostMapping("/api/v1/documents/fit-resume")
    public ResumeFit fitResume(@Valid @RequestBody FitResumeRequest req) {
        return fitToPages.fit(req.design(), req.pages());
    }
}
