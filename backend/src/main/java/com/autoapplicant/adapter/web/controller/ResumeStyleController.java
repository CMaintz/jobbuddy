package com.autoapplicant.adapter.web.controller;

import com.autoapplicant.adapter.web.dto.ai.ResumeStyleRequest;
import com.autoapplicant.adapter.web.dto.pdf.FitResumeRequest;
import com.autoapplicant.domain.document.design.ResumeFit;
import com.autoapplicant.domain.document.design.ResumeStyle;
import com.autoapplicant.port.in.document.FitResumeToPagesUseCase;
import com.autoapplicant.port.in.document.ProposeResumeStyleUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.concurrent.CompletionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * The resume builder's design assists: a style change asked for in words, and fitting the CV to
 * a page count. Both only propose; the builder previews the result and saves nothing until she
 * accepts. The style request sits under {@code /ai} so it shares the AI request budget; fitting
 * makes no model call, so it sits with the other renders.
 */
@RestController
@Tag(name = "Resume builder design")
public class ResumeStyleController {

    private final ProposeResumeStyleUseCase proposeStyle;
    private final FitResumeToPagesUseCase fitToPages;
    private final long requestTimeoutMillis;

    public ResumeStyleController(ProposeResumeStyleUseCase proposeStyle, FitResumeToPagesUseCase fitToPages,
                                 @Value("${app.ai.request-timeout-seconds:1080}") long requestTimeoutSeconds) {
        this.proposeStyle = proposeStyle;
        this.fitToPages = fitToPages;
        this.requestTimeoutMillis = requestTimeoutSeconds * 1000L;
    }

    @Operation(summary = "Propose a change to a resume-builder design from a request in words")
    @ApiResponses(@ApiResponse(responseCode = "422",
            description = "The request changes no setting (code STYLE_EMPTY) or the reply was invalid (STYLE_INVALID)"))
    @PostMapping("/api/v1/ai/resume-style")
    public DeferredResult<ResponseEntity<ResumeStyle>> proposeStyle(@Valid @RequestBody ResumeStyleRequest req) {
        DeferredResult<ResponseEntity<ResumeStyle>> result = new DeferredResult<>(requestTimeoutMillis);
        result.onTimeout(() -> result.setErrorResult(
                ResponseEntity.status(504).body("The style request timed out. Please try again.")));
        proposeStyle.propose(req.request(), req.current())
                .thenAccept(patch -> result.setResult(ResponseEntity.ok(patch)))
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
