package de.cayu.cms.core.ai.control;

import java.util.Map;

import de.cayu.cms.core.common.AddressProblem;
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

    /** The code of a problem as the admin is told it of the AI service — its address is checked like a webhook's. */
    static String addressProblem(final AddressProblem problem) {
        return switch (problem) {
            case INVALID -> "ai.addressInvalid";
            case HTTPS_NEEDED -> "ai.addressHttps";
            case UNKNOWN_HOST -> "ai.addressUnknownHost";
            case PRIVATE_NETWORK -> "ai.addressPrivate";
        };
    }

    public String code() {
        return this.code;
    }

    public RuntimeException toApiError() {
        return this.status == null ? ApiErrors.badRequest(this.code) : ApiErrors.badRequest(this.code, Map.of(ErrorDto.STATUS, this.status));
    }
}
