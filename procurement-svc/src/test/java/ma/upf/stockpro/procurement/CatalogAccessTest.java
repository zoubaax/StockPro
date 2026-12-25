package ma.upf.stockpro.procurement;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = CatalogController.class, properties = {
        "stockpro.core-client=stockpro-core", "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.test"
})
class CatalogAccessTest {
    private static final String URL = "/api/v1/suppliers";
    @Autowired MockMvc api;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean JdbcClient db;

    private Jwt token(String client, String role) {
        return Jwt.withTokenValue("test").header("alg", "RS256").subject("service-account")
                .claim("azp", client)
                .claim("resource_access", Map.of("procurement-svc", Map.of("roles", List.of(role))))
                .build();
    }

    @Test
    void requiresBearerToken() throws Exception {
        api.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(db);
    }

    @Test
    void requiresBothCoreClientAndCatalogRole() throws Exception {
        when(decoder.decode("other")).thenReturn(token("other-client", "catalog.manage"));
        when(decoder.decode("wrong")).thenReturn(token("stockpro-core", "viewer"));
        for (String value : List.of("other", "wrong")) {
            api.perform(get(URL).header("Authorization", "Bearer " + value)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(db);
    }

    @Test
    void validatesOffersBeforeWriting() throws Exception {
        when(decoder.decode("core")).thenReturn(token("stockpro-core", "catalog.manage"));
        api.perform(post(URL + "/1/offers").header("Authorization", "Bearer core")
                .contentType("application/json").content("""
                        {"sku":"S1","designation":"Box","unitPrice":"0.00001","currency":"MAD",
                         "minQuantity":1,"leadDays":0,"active":true}
                        """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        verifyNoInteractions(db);
    }
}
