package org.assimbly.oauth2token.service;

import org.junit.jupiter.api.Test;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TokenServiceRequestTest {

    private static final String REDIRECT_URI = "https://eu01.dovetail.world/oauth2token/production/step-1/";

    private static Map<String, String> parse(String body) {
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            String[] keyValue = pair.split("=", 2);
            params.put(keyValue[0], URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8));
        }
        return params;
    }

    @Test
    void authorizationCodeRequestSendsTheCodeVerifier() {
        String body = TokenService.buildAuthorizationCodeRequest(
                "client", "secret", "offline_access", REDIRECT_URI, "the-code", "verifier-123_abc");

        Map<String, String> params = parse(body);
        assertEquals("authorization_code", params.get("grant_type"));
        assertEquals("the-code", params.get("code"));
        assertEquals("verifier-123_abc", params.get("code_verifier"));
        assertEquals(REDIRECT_URI, params.get("redirect_uri"));
    }

    @Test
    void authorizationCodeRequestWithoutVerifierIsUnchanged() {
        String body = TokenService.buildAuthorizationCodeRequest(
                "client", "secret", "offline_access", REDIRECT_URI, "the-code", null);

        assertEquals("client_id=client&scope=offline_access"
                + "&redirect_uri=https%3A%2F%2Feu01.dovetail.world%2Foauth2token%2Fproduction%2Fstep-1%2F"
                + "&grant_type=authorization_code&client_secret=secret&code=the-code", body);
    }

    @Test
    void blankScopeIsLeftOut() {
        String body = TokenService.buildAuthorizationCodeRequest(
                "client", "secret", "  ", REDIRECT_URI, "the-code", "");

        Map<String, String> params = parse(body);
        assertFalse(params.containsKey("scope"));
        assertFalse(params.containsKey("code_verifier"));
    }

    @Test
    void valuesWithSpecialCharactersAreEncoded() {
        String body = TokenService.buildAuthorizationCodeRequest(
                "client", "s3cr+t&x=1 !", "openid offline_access", REDIRECT_URI, "a/b+c", null);

        Map<String, String> params = parse(body);
        assertEquals("s3cr+t&x=1 !", params.get("client_secret"));
        assertEquals("openid offline_access", params.get("scope"));
        assertEquals("a/b+c", params.get("code"));
    }

    @Test
    void refreshTokenRequestHasNoCodeVerifier() {
        String body = TokenService.buildRefreshTokenRequest(
                "client", "s3cr+t", "offline_access", REDIRECT_URI, "refresh+token/=");

        Map<String, String> params = parse(body);
        assertEquals("refresh_token", params.get("grant_type"));
        assertEquals("refresh+token/=", params.get("refresh_token"));
        assertEquals("s3cr+t", params.get("client_secret"));
        assertFalse(params.containsKey("code_verifier"));
        assertFalse(params.containsKey("code"));
    }
}
