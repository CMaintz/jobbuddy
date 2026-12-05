package com.autoapplicant.usecase.document;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The mapper for model replies that become settings she previews and may save. */
final class StrictJson {

    /*
     * Unknown keys must fail the parse, not be skipped: a reply with "layout" or a misspelt
     * "colour" is a reply the checks never looked at, and skipping it would preview a partial
     * patch. Trailing tokens must fail too, or "{..} {..}" previews only the first object.
     */
    static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
            .build();

    private StrictJson() {}
}
