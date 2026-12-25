package ma.upf.j2ee.backend.security;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import jakarta.security.enterprise.authentication.mechanism.http.OpenIdAuthenticationMechanismDefinition;
import jakarta.security.enterprise.authentication.mechanism.http.openid.ClaimsDefinition;

@Named
@ApplicationScoped
@OpenIdAuthenticationMechanismDefinition(
        providerURI = "${oidcConfig.issuer}",
        clientId = "${oidcConfig.clientId}",
        redirectURI = "${oidcConfig.callback}",
        clientSecret = "${oidcConfig.secret}",
        claimsDefinition = @ClaimsDefinition(callerNameClaim = "sub", callerGroupsClaim = "groups"),
        redirectToOriginalResource = false,
        useNonce = true,
        useSession = true)
public class OidcConfig {
    public String getIssuer() {
        return required("STOCKPRO_OIDC_ISSUER");
    }

    public String getClientId() {
        return required("STOCKPRO_OIDC_CLIENT_ID");
    }

    public String getCallback() {
        return required("STOCKPRO_APP_URL") + "/Callback";
    }

    public String getSecret() {
        return required("STOCKPRO_OIDC_SECRET");
    }

    private String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable " + name);
        }
        return value;
    }
}
