package de.cayu.cms.core.ai.control;

import java.util.Map;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;

/** The AI service did not give an answer that could be used: why, as the code of a message the admin explains. */
public class AiFailure extends RuntimeException {

    private final String code;
    private final String status;

    public AiFailure(final String code, final String status) {
        super(code + (status == null ? "" : " " + status));
        this.code = code;
        this.status = status;
    }

    /**
     * The address of the AI service is checked like a webhook (WebhookSender.problem: https, no private network …), which answers in its own codes
     * ("form.webhookHttps"). The admin says the same of the AI: "ai.addressHttps" — one text per problem on each side.
     */
    static String addressProblem(final String webhookProblem) {
        return webhookProblem.replace("form.webhook", "ai.address");
    }

    public String code() {
        return this.code;
    }

    public RuntimeException toApiError() {
        return this.status == null ? ApiErrors.badRequest(this.code) : ApiErrors.badRequest(this.code, Map.of(ErrorDto.STATUS, this.status));
    }
}
