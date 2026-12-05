package com.autoapplicant.usecase.document;

import com.autoapplicant.domain.document.PromptComposition;
import com.autoapplicant.domain.document.design.CvLayoutRejectedException;
import com.autoapplicant.domain.document.design.CvLayoutRejectedException.Reason;
import com.autoapplicant.domain.document.design.CvLayoutSpec;
import com.autoapplicant.port.in.document.BuildCvLayoutUseCase;
import com.autoapplicant.port.out.ai.ChatProviderPort;
import com.autoapplicant.usecase.ai.AiOperations;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Turns a layout described in her words into a {@link CvLayoutSpec}, or changes the one she is
 * looking at. The model sees only the layout (no name, contact or CV text), writes data in the
 * spec vocabulary rather than Typst, and its reply is validated before anyone sees it.
 */
@Service
public class CvLayoutBuilderService implements BuildCvLayoutUseCase {

    private static final String PALETTE = "palette";
    private static final String SECTIONS = "sections";

    private static final TypeReference<Map<String, Object>> JSON_OBJECT = new TypeReference<>() {};

    /*
     * The model cannot be trusted to judge whether she asked for colours, and a palette's accent
     * overrides her theme colour, which would make every later colour style request do nothing.
     * So a new palette is taken only when her own words name a colour, in Danish or English. Words
     * with a common non-colour sense ("sort the sections", "white space", "no accent on headings")
     * are left out on purpose: a false positive lets an unrequested palette override her theme.
     * The Danish stems may sit at the end of a compound ("mørkeblå", "lysegrå").
     */
    private static final Pattern ASKS_FOR_COLOUR = Pattern.compile(
            "#[0-9a-f]{3,6}\\b"
                    + "|\\b(colou?r\\w*|palet\\w*|blue|green|red|navy|teal|turquoise|black|gr[ae]y|purple|violet"
                    + "|orange|yellow|pink|brown|gold\\w*|beige|burgundy|bordeaux|lilla|turkis\\w*|guld\\w*)\\b"
                    + "|\\b\\w*(farve\\w*|blå\\w*|grøn\\w*|grå\\w*|røde?|gule?|brune?|hvide?)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private static final String SYSTEM_PROMPT = """
            You design the layout of a CV: where its sections sit and how the page is drawn. You never
            write CV text or code. Reply with one JSON object, the complete layout, using only these
            keys and values; leave out any key whose default is what she wants:
            %s
            Leave out "palette" unless she asks for colours: her theme already sets them. To remove
            colours she asked for earlier, set "palette" to null.
            When you write "sections", place every section id in one of the lists unless she asks to
            leave a section out; a section in neither list does not print.
            When a current layout is given, change only what she asks for and repeat every other key
            of the current layout unchanged.
            If she asks for something these keys cannot do, reply {}.""".formatted(CvLayoutSpec.vocabulary());

    private final ChatProviderPort aiProvider;

    public CvLayoutBuilderService(@Qualifier("generationAiProvider") ChatProviderPort aiProvider) {
        this.aiProvider = aiProvider;
    }

    @Override
    @Async("userAiTaskExecutor")
    public CompletableFuture<Map<String, Object>> build(String request, Map<String, Object> current) {
        try {
            if (current != null) CvLayoutSpec.parse(current);
            return CompletableFuture.completedFuture(propose(request, current));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * One retry, carrying the validation error: a model usually fixes a named key on the second
     * try, and a third call would mostly spend her AI budget on a request it cannot express.
     */
    private Map<String, Object> propose(String request, Map<String, Object> current) {
        boolean colours = ASKS_FOR_COLOUR.matcher(request).find();
        String user = userPrompt(request, current);
        String reply = ask(user);
        try {
            return checked(reply, current, colours);
        } catch (InvalidReply first) {
            String retry = user + "\n\n## Your previous reply\n" + reply
                    + "\n\nIt was refused: " + first.getMessage()
                    + "\nReply again with the complete layout, using only the keys and values listed.";
            try {
                return checked(ask(retry), current, colours);
            } catch (InvalidReply second) {
                throw new CvLayoutRejectedException(Reason.INVALID,
                        "The model did not return a valid CV layout", second.getCause());
            }
        }
    }

    private String ask(String user) {
        return aiProvider.generateJson(new PromptComposition(SYSTEM_PROMPT, user, "", "", "", "", user),
                AiOperations.CV_LAYOUT);
    }

    private static String userPrompt(String request, Map<String, Object> current) {
        String layout = current == null ? "" : "## Current layout\n" + json(current) + "\n\n";
        return layout + "## Request\n" + request;
    }

    /**
     * The palette is settled before validating, so a palette that is about to be dropped cannot
     * spend the retry.
     */
    private static Map<String, Object> checked(String replyText, Map<String, Object> current, boolean colours) {
        Map<String, Object> reply = parse(replyText);
        // Checked before the palette is carried over, or "{}" would come back as her palette alone.
        if (reply.isEmpty()) throw new CvLayoutRejectedException(Reason.EMPTY, "The request names no layout change");
        Map<String, Object> spec = withPalette(over(current, reply), current, colours);
        if (spec.isEmpty()) throw new CvLayoutRejectedException(Reason.EMPTY, "The reply only changed colours");
        CvLayoutSpec parsed = validated(spec);
        if (current != null && parsed.equals(CvLayoutSpec.parse(current))) {
            throw new CvLayoutRejectedException(Reason.EMPTY, "The reply changes nothing in the layout");
        }
        return spec;
    }

    /**
     * The palette she asked for on an earlier turn stays unless this turn is about colour and the
     * reply names a palette (null removes it). A palette she did not ask for is dropped.
     */
    private static Map<String, Object> withPalette(Map<String, Object> reply, Map<String, Object> current,
                                                   boolean colours) {
        Map<String, Object> spec = new LinkedHashMap<>(reply);
        Object kept = current == null ? null : current.get(PALETTE);
        if (!colours || !reply.containsKey(PALETTE)) spec.put(PALETTE, kept);
        if (spec.get(PALETTE) == null) spec.remove(PALETTE);
        return spec;
    }

    /**
     * The reply laid over the current layout, a group at a time, so a model that answers a refine
     * turn with only what it changed does not reset her other choices to their defaults. Section
     * placement is replaced whole: merged per column, moving to one column would keep the old side
     * list and be refused.
     */
    private static Map<String, Object> over(Map<String, Object> current, Map<String, Object> reply) {
        if (current == null) return reply;
        Map<String, Object> merged = new LinkedHashMap<>(current);
        merged.remove(PALETTE);
        reply.forEach((key, value) -> {
            if (value instanceof Map<?, ?> group && merged.get(key) instanceof Map<?, ?> was
                    && !SECTIONS.equals(key)) {
                Map<Object, Object> both = new LinkedHashMap<>(was);
                both.putAll(group);
                merged.put(key, both);
            } else {
                merged.put(key, value);
            }
        });
        return merged;
    }

    private static CvLayoutSpec validated(Map<String, Object> spec) {
        try {
            return CvLayoutSpec.parse(spec);
        } catch (IllegalArgumentException e) {
            throw new InvalidReply(e.getMessage(), e);
        }
    }

    private static Map<String, Object> parse(String reply) {
        try {
            return StrictJson.MAPPER.readValue(AiResponseParser.extractJsonObject(reply), JSON_OBJECT);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new InvalidReply("the reply was not one JSON object", e);
        }
    }

    private static String json(Map<String, Object> spec) {
        try {
            return StrictJson.MAPPER.writeValueAsString(spec);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A parsed spec map always serialises", e);
        }
    }

    /** A reply outside the vocabulary; the message is safe to show the model on the retry. */
    private static final class InvalidReply extends RuntimeException {
        InvalidReply(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
