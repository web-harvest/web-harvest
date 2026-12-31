package org.webharvest.runtime.service;

import org.webharvest.runtime.client.ClientContext;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;
import org.webharvest.semantic.SourceOrigin;

/**
 * Package-private test and in-module accessor; production headless clients use
 * {@link WebHarvestService#validateGenerationBoundXml(String)} and
 * {@link WebHarvestService#executeWithGenerationBoundValidation}.
 */
final class GenerationBoundServiceAccess {

    private final WebHarvestServiceImpl service;

    GenerationBoundServiceAccess(WebHarvestServiceImpl service) {
        this.service = service;
    }

    /**
     * Validates {@code xml} structurally against the service's currently published registry
     * generation. Not synchronized with admission; callers must pass the returned token to
     * {@link #execute(GenerationBoundXmlValidationToken, String, ClientContext, SessionOptions)}
     * before the dispatch lifetime changes.
     *
     * @param xml configuration XML
     * @return immutable validation token
     */
    GenerationBoundXmlValidationToken validateXml(String xml) {
        return service.validateGenerationBoundXml(xml);
    }

    /**
     * Admits and executes the exact XML bound to {@code token}.
     *
     * @param token validation token from {@link #validateXml(String)}
     * @param xml same XML input used to obtain the token
     * @param client optional client association
     * @param options session options
     * @return admitted session
     */
    ScraperSession execute(
            GenerationBoundXmlValidationToken token,
            String xml,
            ClientContext client,
            SessionOptions options) {
        return service.executeWithGenerationBoundValidation(token, xml, client, options);
    }

}