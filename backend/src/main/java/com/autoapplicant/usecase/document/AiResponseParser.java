package com.autoapplicant.usecase.document;

import tools.jackson.databind.JsonNode;

/** Utility for cleaning raw AI text responses before JSON parsing. */
public final class AiResponseParser {

    private AiResponseParser() {}

    public static String extractJsonObject(String value) {
        String json = stripCodeFence(value);
        int first = json.indexOf('{');
        int last = json.lastIndexOf('}');
        if (first < 0 || last <= first) {
            throw new IllegalArgumentException("AI response was not a JSON object");
        }
        return json.substring(first, last + 1).trim();
    }

    /** Replaces em/en dashes with regular hyphens — house style for all AI output. */
    public static String sanitize(String text) {
        if (text == null) return null;
        return text.replace('—', '-')   // em dash
                   .replace('–', '-');   // en dash
    }

    /**
     * A whole number the model may also write as text ("78.5", " 64"), truncated as Jackson 2's
     * asInt did. Jackson 3's asInt gives up on any text that is not a plain integer.
     */
    public static int wholeNumber(JsonNode node, int fallback) {
        if (!node.isString()) {
            return node.asInt(fallback);
        }
        try {
            return (int) Double.parseDouble(node.asString().strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String stripCodeFence(String value) {
        if (value.startsWith("```")) {
            int firstLine = value.indexOf('\n');
            int lastFence = value.lastIndexOf("```");
            if (firstLine >= 0 && lastFence > firstLine) {
                return value.substring(firstLine + 1, lastFence).trim();
            }
        }
        return value;
    }
}
