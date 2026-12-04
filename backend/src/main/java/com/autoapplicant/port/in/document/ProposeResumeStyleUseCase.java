package com.autoapplicant.port.in.document;

import com.autoapplicant.domain.document.design.ResumeStyle;
import java.util.concurrent.CompletableFuture;

public interface ProposeResumeStyleUseCase {

    /**
     * Turns a request in her own words ("tighter", "less colour") into a patch of the builder's
     * design settings. Nothing is saved; the client previews the patch and she decides.
     *
     * @param current the CV's style now; the patch may only name its sections
     * @return a patch inside the builder's controls; fails with
     *     {@link com.autoapplicant.domain.document.design.ResumeStyleRejectedException} when the
     *     model's reply changes nothing or leaves those controls
     */
    CompletableFuture<ResumeStyle> propose(String request, ResumeStyle current);
}
