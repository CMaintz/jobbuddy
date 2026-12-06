package com.autoapplicant.domain.document;

public record PromptComposition(
        String systemPrompt,
        String userPromptTemplate,
        String cvContext,
        String jobDescription,
        String writingStyleMemory,
        String outputConstraints,
        String resolvedFinalPrompt
) {

    /**
     * A composition whose user prompt is already fully assembled.
     *
     * <p>{@code userPromptTemplate} and {@code resolvedFinalPrompt} both hold {@code userPrompt},
     * and the four context fields are empty strings. Use the canonical constructor when a context
     * field has to travel on its own.
     */
    public static PromptComposition of(String systemPrompt, String userPrompt) {
        return new PromptComposition(systemPrompt, userPrompt, "", "", "", "", userPrompt);
    }
}
