package com.autoapplicant.usecase.ai;

import com.autoapplicant.domain.ai.AiAnalysisResult;
import com.autoapplicant.domain.ai.AnalysisDimensions;
import com.autoapplicant.domain.ai.RiskAssessment;
import com.autoapplicant.usecase.document.AiResponseParser;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure, deterministic parser for the AI CV-analysis JSON response. The mapping (dimensions, server-side score weighting, risk block)
 * can be regression-tested against a golden set of recorded responses without invoking a model.
 */
@Service
public class AnalysisResponseParser {

    private static final Logger log = LoggerFactory.getLogger(AnalysisResponseParser.class);

    private final ObjectMapper objectMapper;

    public AnalysisResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Parses the structured analysis; falls back to raw text when the JSON is broken. */
    public AiAnalysisResult parse(String response) {
        try {
            JsonNode node = objectMapper.readTree(AiResponseParser.extractJsonObject(response));

            // Dimensional scores (job-targeted analyses). When complete, the overall
            // score is computed server-side from the fixed weights, not trusted from the model.
            AnalysisDimensions dimensions = parseDimensions(node.path("dimensions"));
            int score = dimensions != null && dimensions.isComplete()
                    ? dimensions.weightedScore()
                    : Math.max(0, Math.min(100, AiResponseParser.wholeNumber(node.path("score"), 0)));

            return new AiAnalysisResult(stringList(node, "suggestions"), score, response,
                    node.path("summary").asString(null),
                    stringList(node, "strengths"), stringList(node, "gaps"),
                    dimensions, parseRisk(node.path("risk")));
        } catch (Exception e) {
            log.warn("Analysis response was not valid JSON — returning raw text: {}", e.getMessage());
            return AiAnalysisResult.unstructured(response);
        }
    }

    /** Collects a JSON array field into a list of its element texts, preserving order. */
    private static List<String> stringList(JsonNode node, String field) {
        List<String> values = new ArrayList<>();
        node.path(field).forEach(element -> values.add(element.asString("")));
        return values;
    }

    /** Parses the posting/employer risk block (job-targeted analyses only); null when absent. */
    private static RiskAssessment parseRisk(JsonNode node) {
        if (node == null || !node.isObject()) return null;
        List<RiskAssessment.RiskSignal> signals = new ArrayList<>();
        for (JsonNode s : node.path("signals")) {
            String label = s.path("label").asString(null);
            if (label == null || label.isBlank()) continue;
            signals.add(new RiskAssessment.RiskSignal(
                    label, s.path("severity").asString("LOW"), s.path("note").asString(null)));
        }
        return new RiskAssessment(
                enumOrDefault(node.path("legitimacy").asString(null),
                        RiskAssessment.Legitimacy.class, RiskAssessment.Legitimacy.NOT_ASSESSED),
                node.path("legitimacyNote").asString(null),
                signals,
                enumOrDefault(node.path("compensationReliability").asString(null),
                        RiskAssessment.CompensationReliability.class, RiskAssessment.CompensationReliability.UNKNOWN),
                node.path("compensationNote").asString(null));
    }

    private static <E extends Enum<E>> E enumOrDefault(String value, Class<E> type, E fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase().replace(' ', '_').replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static AnalysisDimensions parseDimensions(JsonNode node) {
        if (node == null || !node.isObject()) return null;
        return new AnalysisDimensions(
                intOrNull(node, "technicalSkills"),
                intOrNull(node, "experience"),
                intOrNull(node, "cultureFit"),
                intOrNull(node, "careerAlignment"),
                node.path("location").asString(null),
                node.path("locationNote").asString(null));
    }

    private static Integer intOrNull(JsonNode node, String field) {
        return node.path(field).isNumber() ? node.path(field).asInt() : null;
    }
}
