package com.autoapplicant.usecase.document;

import com.autoapplicant.domain.document.PromptComposition;
import com.autoapplicant.domain.document.design.ResumeStyle;
import com.autoapplicant.domain.document.design.ResumeStyleRejectedException;
import com.autoapplicant.domain.document.design.ResumeStyleRejectedException.Reason;
import com.autoapplicant.domain.document.design.ResumeStyleRules;
import com.autoapplicant.port.in.document.ProposeResumeStyleUseCase;
import com.autoapplicant.port.out.ai.ChatProviderPort;
import com.autoapplicant.usecase.ai.AiOperations;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a style request in her words into a patch of the builder's design settings. The model
 * sees only the style (no name, contact or CV text) and its reply is checked against the
 * builder's controls before anyone sees it.
 */
@Service
public class ResumeStyleService implements ProposeResumeStyleUseCase {

    /*
     * Unknown keys must fail the parse, not be skipped: a reply with "layout" or a misspelt
     * "colour" is a reply the checks never looked at, and skipping it would preview a partial patch.
     */
    private static final ObjectMapper STRICT_JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
            .build();

    private static final String SYSTEM_PROMPT = """
            You change how a CV looks by editing its design settings. You never touch its text.
            Reply with one JSON object holding only the settings that change, in this shape:
            {"theme": {"color": "#rrggbb", "textColor": "#rrggbb", "font": "...", "scale": 1,
                       "lineSpacing": 1.5, "sectionSpacing": 20},
             "sectionStyles": {"<section id>": {"font": "...", "bold": true, "italic": false,
                                                "color": "#rrggbb", "scale": 1}},
             "mainOrder": ["<section id>"], "sideOrder": ["<section id>"], "hidden": ["<section id>"]}
            Leave out every key that stays the same and use no other keys.
            - theme.color colours headings and accents; theme.textColor colours body text.
            - font is one of: %s.
            - theme.scale is the text size, one of %s.
            - theme.lineSpacing is %s to %s; theme.sectionSpacing is %s to %s (the gap between sections).
            - A section style changes only the fields it names; its scale is %s to %s.
            - Section ids are the ones in the current settings; sectionStyles may also style "header"
              (name and contact line) and "custom". mainOrder and sideOrder are the two
              columns; together they list every section exactly once. hidden is the full list of
              hidden sections.
            If the request asks for something these settings cannot do, reply {}.""".formatted(
            String.join(", ", ResumeStyleRules.OFFERED_FONTS), ResumeStyleRules.SCALE_LEVELS,
            ResumeStyleRules.LINE_SPACING.min(), ResumeStyleRules.LINE_SPACING.max(),
            ResumeStyleRules.SECTION_SPACING.min(), ResumeStyleRules.SECTION_SPACING.max(),
            ResumeStyleRules.SECTION_SCALE.min(), ResumeStyleRules.SECTION_SCALE.max());

    private final ChatProviderPort aiProvider;

    public ResumeStyleService(@Qualifier("generationAiProvider") ChatProviderPort aiProvider) {
        this.aiProvider = aiProvider;
    }

    @Override
    @Async("userAiTaskExecutor")
    public CompletableFuture<ResumeStyle> propose(String request, ResumeStyle current) {
        try {
            String reply = aiProvider.generateJson(composition(request, current), AiOperations.RESUME_STYLE);
            ResumeStyle patch = parse(reply);
            ResumeStyleRules.check(patch, current);
            return CompletableFuture.completedFuture(patch);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static PromptComposition composition(String request, ResumeStyle current) {
        String user = "## Current settings\n" + json(current) + "\n\n## Request\n" + request;
        return new PromptComposition(SYSTEM_PROMPT, user, "", "", "", "", user);
    }

    private static ResumeStyle parse(String reply) {
        try {
            return STRICT_JSON.readValue(AiResponseParser.extractJsonObject(reply), ResumeStyle.class);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new ResumeStyleRejectedException(Reason.INVALID, "The reply was not a valid style patch", e);
        }
    }

    private static String json(ResumeStyle style) {
        try {
            return STRICT_JSON.writeValueAsString(style);
        } catch (JacksonException e) {
            throw new IllegalStateException("A style record always serialises", e);
        }
    }
}
