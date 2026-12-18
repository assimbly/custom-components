package org.assimbly.oauth2token.service;

import java.io.*;
import jakarta.ws.rs.*;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.apache.commons.lang3.StringUtils;
import org.apache.log4j.Logger;
import org.assimbly.oauth2token.exception.OAuth2TokenException;
import org.assimbly.oauth2token.tenant.TenantVariableManager;
import org.json.JSONObject;
import org.assimbly.auth.endpoint.annotation.Secured;
import org.assimbly.tenantvariables.TenantVariablesProcessor;

import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Path("/")
@Secured
public class TokenService {

    private static final Logger log = Logger.getLogger(TokenService.class);

    public static final String OAUTH2_PREFIX = "oauth2_";
    public static final String OAUTH2_URI_TOKEN_SUFFIX = "_uri_token";
    public static final String OAUTH2_SCOPE_SUFFIX = "_scope";
    public static final String OAUTH2_CLIENT_ID_SUFFIX = "_client_id";
    public static final String OAUTH2_CLIENT_SECRET_SUFFIX = "_client_secret";
    public static final String OAUTH2_EXPIRE_DATE_SUFFIX = "_expire_date";
    public static final String OAUTH2_ACCESS_TOKEN_SUFFIX = "_access_token";
    public static final String OAUTH2_REFRESH_TOKEN_SUFFIX = "_refresh_token";
    public static final String OAUTH2_REFRESH_FLAG_SUFFIX = "_refresh_flag";
    public static final String OAUTH2_REDIRECT_URI_SUFFIX = "_redirect_uri";
    public static final String OAUTH2_CREDENTIALS_TYPE_URI_SUFFIX = "_credentials_type";
    public static final String OAUTH2_TOKEN_TENANT_VAR_SUFFIX = "_token_global_var";
    public static final String OAUTH2_CODE_VERIFIER_SUFFIX = "_code_verifier";

    private static final String SERVICE_PARAM_EXPIRES_IN = "expires_in";
    private static final String SERVICE_PARAM_ACCESS_TOKEN = "access_token";
    private static final String SERVICE_PARAM_REFRESH_TOKEN = "refresh_token";
    private static final String SERVICE_PARAM_ERROR = "error";
    private static final String SERVICE_PARAM_ERROR_DESCRIPTION = "error_description";

    private static final String GOOGLE_CLIENT_ID = System.getenv("GOOGLE_CLIENT_ID");
    private static final String GOOGLE_CLIENT_SECRET = System.getenv("GOOGLE_CLIENT_SECRET");
    private static final String CREDENTIALS_TYPE_CUSTOM = "custom";

    // call service to get token information
    @GET
    @Consumes("application/json")
    @Produces("application/json")
    @Path("/info")
    public Map<String, String> tokenInfo(
            @QueryParam("id") String id,
            @QueryParam("tenant") String tenant,
            @QueryParam("code") String code
    ) {
        Map<String, String> tokenInfoMap = new ConcurrentHashMap<>();

        tenant = tenant.toLowerCase();
        String environment = TenantVariablesProcessor.getEnvironment();

        // specific tenant variables names
        String uriTokenVarName = OAUTH2_PREFIX + id + OAUTH2_URI_TOKEN_SUFFIX;
        String scopeVarName = OAUTH2_PREFIX + id + OAUTH2_SCOPE_SUFFIX;
        String clientIdVarName = OAUTH2_PREFIX + id + OAUTH2_CLIENT_ID_SUFFIX;
        String clientSecretVarName = OAUTH2_PREFIX + id + OAUTH2_CLIENT_SECRET_SUFFIX;
        String expireDateVarName = OAUTH2_PREFIX + id + OAUTH2_EXPIRE_DATE_SUFFIX;
        String accessTokenVarName = OAUTH2_PREFIX + id + OAUTH2_ACCESS_TOKEN_SUFFIX;
        String refreshTokenVarName = OAUTH2_PREFIX + id + OAUTH2_REFRESH_TOKEN_SUFFIX;
        String refreshFlagVarName = OAUTH2_PREFIX + id + OAUTH2_REFRESH_FLAG_SUFFIX;
        String redirectUriVarName = OAUTH2_PREFIX + id + OAUTH2_REDIRECT_URI_SUFFIX;
        String credentialsTypeVarName = OAUTH2_PREFIX + id + OAUTH2_CREDENTIALS_TYPE_URI_SUFFIX;
        String tokenTenantVarName = OAUTH2_PREFIX + id + OAUTH2_TOKEN_TENANT_VAR_SUFFIX;
        String codeVerifierVarName = OAUTH2_PREFIX + id + OAUTH2_CODE_VERIFIER_SUFFIX;

        // check if there's a tenant variable inside tenantVar, and return real value
        String scope = TenantVariableManager.getTenantVariableValue(scopeVarName, tenant, environment);
        String clientId = TenantVariableManager.getTenantVariableValue(clientIdVarName, tenant, environment);
        String clientSecret = TenantVariableManager.getTenantVariableValue(clientSecretVarName, tenant, environment);
        String redirectUri = TenantVariableManager.getTenantVariableValue(redirectUriVarName, tenant, environment);
        String uriToken = TenantVariableManager.getTenantVariableValue(uriTokenVarName, tenant, environment);
        String credentialsType = TenantVariableManager.getTenantVariableValue(credentialsTypeVarName, tenant, environment);
        String tokenTenantVar = TenantVariableManager.getTenantVariableValue(tokenTenantVarName, tenant, environment);
        // PKCE (RFC 7636): set by the front-end when the authorization request carried a code challenge
        String codeVerifier = TenantVariableManager.getTenantVariableValue(codeVerifierVarName, tenant, environment);

        boolean customCredentialsType = StringUtils.isEmpty(credentialsType) ||
                credentialsType.equals(CREDENTIALS_TYPE_CUSTOM);

        // prepare data to send
        String urlParameters = buildAuthorizationCodeRequest(
                customCredentialsType ? clientId : GOOGLE_CLIENT_ID,
                customCredentialsType ? clientSecret : GOOGLE_CLIENT_SECRET,
                scope, redirectUri, code, codeVerifier);

        // call service
        try {
            callService(tokenInfoMap, uriToken, urlParameters);
        } finally {
            // a code verifier is only valid for one authorization code
            if (StringUtils.isNotEmpty(codeVerifier)) {
                TenantVariableManager.saveTenantVariable(codeVerifierVarName, "", tenant, environment);
            }
        }

        // save token info into tenant vars
        String expiresIn = tokenInfoMap.get(SERVICE_PARAM_EXPIRES_IN);
        if(expiresIn!=null && !expiresIn.isEmpty()) {
            TenantVariableManager.saveTenantVariable(expireDateVarName, expiresIn, tenant, environment);
        }
        String accessToken = tokenInfoMap.get(SERVICE_PARAM_ACCESS_TOKEN);
        if(accessToken!=null && !accessToken.isEmpty()) {
            TenantVariableManager.saveTenantVariable(accessTokenVarName, accessToken, tenant, environment);
            TenantVariableManager.discoverAndSaveTenantVariable(tokenTenantVar, accessToken, tenant, environment);
        }
        String refreshToken = tokenInfoMap.get(SERVICE_PARAM_REFRESH_TOKEN);
        if(refreshToken!=null && !refreshToken.isEmpty()) {
            TenantVariableManager.saveTenantVariable(refreshTokenVarName, refreshToken, tenant, environment);
        }

        // set refresh flag to inactive
        TenantVariableManager.saveTenantVariable(refreshFlagVarName, "0", tenant, environment);

        // return token info hashmap
        return tokenInfoMap;
    }

    // call service to refresh token information
    public static String refreshTokenInfo(String id, String environment, String tenant) {
        Map<String, String> tokenInfoMap = new ConcurrentHashMap<>();
        String accessToken = null;

        // specific tenant variables names
        String uriTokenVarName = OAUTH2_PREFIX + id + OAUTH2_URI_TOKEN_SUFFIX;
        String scopeVarName = OAUTH2_PREFIX + id + OAUTH2_SCOPE_SUFFIX;
        String clientIdVarName = OAUTH2_PREFIX + id + OAUTH2_CLIENT_ID_SUFFIX;
        String clientSecretVarName = OAUTH2_PREFIX + id + OAUTH2_CLIENT_SECRET_SUFFIX;
        String expireDateVarName = OAUTH2_PREFIX + id + OAUTH2_EXPIRE_DATE_SUFFIX;
        String accessTokenVarName = OAUTH2_PREFIX + id + OAUTH2_ACCESS_TOKEN_SUFFIX;
        String refreshTokenVarName = OAUTH2_PREFIX + id + OAUTH2_REFRESH_TOKEN_SUFFIX;
        String refreshFlagVarName = OAUTH2_PREFIX + id + OAUTH2_REFRESH_FLAG_SUFFIX;
        String redirectUriVarName = OAUTH2_PREFIX + id + OAUTH2_REDIRECT_URI_SUFFIX;
        String credentialsTypeVarName = OAUTH2_PREFIX + id + OAUTH2_CREDENTIALS_TYPE_URI_SUFFIX;

        try {
            // set refresh flag to active
            TenantVariableManager.saveTenantVariable(refreshFlagVarName, "1", tenant, environment);

            // check if there's a tenant variable inside tenantVar, and return real value
            String scope = TenantVariableManager.getTenantVariableValue(scopeVarName, tenant, environment);
            String clientId = TenantVariableManager.getTenantVariableValue(clientIdVarName, tenant, environment);
            String clientSecret = TenantVariableManager.getTenantVariableValue(clientSecretVarName, tenant, environment);
            String redirectUri = TenantVariableManager.getTenantVariableValue(redirectUriVarName, tenant, environment);
            String refreshToken = TenantVariableManager.getTenantVariableValue(refreshTokenVarName, tenant, environment);
            String uriToken = TenantVariableManager.getTenantVariableValue(uriTokenVarName, tenant, environment);
            String credentialsType = TenantVariableManager.getTenantVariableValue(credentialsTypeVarName, tenant, environment);

            boolean customCredentialsType = StringUtils.isEmpty(credentialsType) ||
                    credentialsType.equals(CREDENTIALS_TYPE_CUSTOM);

            // prepare data to send
            String urlParameters = buildRefreshTokenRequest(
                    customCredentialsType ? clientId : GOOGLE_CLIENT_ID,
                    customCredentialsType ? clientSecret : GOOGLE_CLIENT_SECRET,
                    scope, redirectUri, refreshToken);

            // call service
            callService(tokenInfoMap, uriToken, urlParameters);

            // save token info into tenant vars
            String expiresInResp = tokenInfoMap.get(SERVICE_PARAM_EXPIRES_IN);
            if(expiresInResp!=null && !expiresInResp.isEmpty()) {
                TenantVariableManager.saveTenantVariable(expireDateVarName, expiresInResp, tenant, environment);
            }
            String accessTokenResp = tokenInfoMap.get(SERVICE_PARAM_ACCESS_TOKEN);
            if(accessTokenResp!=null && !accessTokenResp.isEmpty()) {
                TenantVariableManager.saveTenantVariable(accessTokenVarName, accessTokenResp, tenant, environment);
                accessToken = accessTokenResp;
            }
            String refreshTokenResp = tokenInfoMap.get(SERVICE_PARAM_REFRESH_TOKEN);
            if(refreshTokenResp!=null && !refreshTokenResp.isEmpty()) {
                TenantVariableManager.saveTenantVariable(refreshTokenVarName, refreshTokenResp, tenant, environment);
            }

        } catch (OAuth2TokenException e) {
            log.error("Error refresh token (oauth2)", e);
            throw e;
        } catch (Exception e) {
            log.error("Error refresh token (oauth2)", e);
            throw new OAuth2TokenException("Error refresh token (oauth2)", e);
        } finally {
            // set refresh flag to inactive
            TenantVariableManager.saveTenantVariable(refreshFlagVarName, "0", tenant, environment);
        }

        // return new access token
        return accessToken;
    }

    // form body of the authorization code request (RFC 6749 4.1.3, with RFC 7636 code_verifier when set)
    static String buildAuthorizationCodeRequest(String clientId, String clientSecret, String scope,
                                                String redirectUri, String code, String codeVerifier) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", clientId);
        if (StringUtils.isNotBlank(scope)) {
            params.put("scope", scope);
        }
        params.put("redirect_uri", redirectUri);
        params.put("grant_type", "authorization_code");
        params.put("client_secret", clientSecret);
        params.put("code", code);
        if (StringUtils.isNotEmpty(codeVerifier)) {
            params.put("code_verifier", codeVerifier);
        }
        return formEncode(params);
    }

    // form body of the refresh token request (RFC 6749 6)
    static String buildRefreshTokenRequest(String clientId, String clientSecret, String scope,
                                           String redirectUri, String refreshToken) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", clientId);
        if (StringUtils.isNotBlank(scope)) {
            params.put("scope", scope);
        }
        params.put("redirect_uri", redirectUri);
        params.put("grant_type", "refresh_token");
        params.put("client_secret", clientSecret);
        params.put("refresh_token", refreshToken);
        return formEncode(params);
    }

    // application/x-www-form-urlencoded, so values with spaces, '&', '+' or '=' reach the server unchanged
    private static String formEncode(Map<String, String> params) {
        return params.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(
                        entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static void callService(
            Map<String, String> tokenInfoMap,
            String uriToken,
            String urlParameters
    ) {
        URI uri = URI.create(uriToken);

        try {
            URL url = uri.toURL();
            HttpURLConnection con = (HttpURLConnection) url.openConnection();
            con.setDoOutput(true);
            con.setInstanceFollowRedirects(false);
            con.setRequestMethod("POST");
            con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            con.setUseCaches(false);

            try (OutputStreamWriter wr = new OutputStreamWriter(con.getOutputStream())) {

                wr.write(urlParameters);
                wr.flush();

                int codeResp = con.getResponseCode();
                InputStream stream = (codeResp >= 200 && codeResp < 400)
                        ? con.getInputStream()
                        : con.getErrorStream();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {

                    String tokenInfoResp = reader.lines()
                            .collect(Collectors.joining(System.lineSeparator()));

                    JSONObject tokenInfoJson = new JSONObject(tokenInfoResp);
                    if (!tokenInfoJson.isNull(SERVICE_PARAM_ERROR)) {
                        log.info("tokenInfoResp > " + tokenInfoResp);
                        String error = tokenInfoJson.has(SERVICE_PARAM_ERROR)
                                ? tokenInfoJson.getString(SERVICE_PARAM_ERROR) : "";
                        String errorDescription = tokenInfoJson.has(SERVICE_PARAM_ERROR_DESCRIPTION)
                                ? tokenInfoJson.getString(SERVICE_PARAM_ERROR_DESCRIPTION) : "";
                        throw new OAuth2TokenException(error + " - " + errorDescription);
                    } else {
                        int expiresIn = tokenInfoJson.getInt(SERVICE_PARAM_EXPIRES_IN);
                        Instant expiresAt = Instant.now().plusSeconds(expiresIn);
                        String accessToken = tokenInfoJson.getString(SERVICE_PARAM_ACCESS_TOKEN);
                        String refreshToken = tokenInfoJson.optString(SERVICE_PARAM_REFRESH_TOKEN);
                        tokenInfoMap.put(SERVICE_PARAM_EXPIRES_IN, String.valueOf(expiresAt.toEpochMilli()));
                        tokenInfoMap.put(SERVICE_PARAM_ACCESS_TOKEN, accessToken);
                        tokenInfoMap.put(SERVICE_PARAM_REFRESH_TOKEN, refreshToken);
                    }
                }
            }
        } catch (IOException e) {
            log.error("Error calling the service, with the following parameters: " + urlParameters, e);
            throw new OAuth2TokenException("OAuth2 token endpoint cannot be reached: " + e.getMessage(), e);
        }

    }

}
