package de.cayu.cms.core.auth;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

import de.cayu.cms.core.auth.control.AuthRequestLimiter;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/** Too many requests from one sender to signing in and passkeys are refused before any work; asking whether one is signed in is not counted. */
@QuarkusTest
class AuthRequestFilterTest {

    /** A small limit, so the test does not need dozens of requests. */
    private static final int LIMIT = 3;
    /** The limit of all other tests (cayu.auth.requests-per-sender in the test profile). */
    private static final int TEST_PROFILE_LIMIT = 1_000_000;
    /** Unknown invitation: answers 404 while the limit allows it. */
    private static final String INVITE = "/api/auth/invite/unknown";
    private static final String STATUS = "/api/auth/status";
    private static final String CHALLENGE = "/q/webauthn/login-options-challenge";
    private static final String WEBSITE = "/index.html";
    /** The tests run on this machine, which is never limited: Caddy (a trusted proxy) names a visitor from outside (TEST-NET-1, RFC 5737). */
    private static final String FORWARDED_FOR = "X-Forwarded-For";
    private static final String VISITOR = "192.0.2.1";
    private static final int OK = 200;
    private static final int NOT_FOUND = 404;
    private static final int TOO_MANY_REQUESTS = 429;

    @Inject
    AuthRequestLimiter limiter;

    @BeforeEach
    void smallLimit() {
        this.limiter.reset();
        this.limiter.limit(LIMIT);
    }

    @AfterEach
    void usualLimit() {
        this.limiter.reset();
        this.limiter.limit(TEST_PROFILE_LIMIT);
    }

    @Test
    void theRequestBeyondTheLimitIsRefused() {
        for (int request = 0; request < LIMIT; request++) {
            given().header(FORWARDED_FOR, VISITOR).when().get(INVITE).then().statusCode(NOT_FOUND);
        }
        given().header(FORWARDED_FOR, VISITOR).when().get(INVITE).then().statusCode(TOO_MANY_REQUESTS).body("code", is("auth.tooManyAttempts"));
        // the passkey challenges count with them
        given().header(FORWARDED_FOR, VISITOR).when().post(CHALLENGE).then().statusCode(TOO_MANY_REQUESTS);
    }

    @Test
    void thisMachineIsNotLimited() {
        for (int request = 0; request <= LIMIT; request++) {
            given().when().get(INVITE).then().statusCode(NOT_FOUND);
        }
    }

    @Test
    void askingWhetherSignedInIsNotCounted() {
        for (int request = 0; request <= LIMIT; request++) {
            given().header(FORWARDED_FOR, VISITOR).when().get(STATUS).then().statusCode(OK);
        }
        given().header(FORWARDED_FOR, VISITOR).when().get(INVITE).then().statusCode(NOT_FOUND);
    }
}
