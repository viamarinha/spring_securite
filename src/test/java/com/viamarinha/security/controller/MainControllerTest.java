package com.viamarinha.security.controller;

import com.viamarinha.security.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Premier test de MainController : jusqu'ici ce contrôleur n'était couvert par aucun test,
// ni unitaire ni d'intégration. C'est ce qui explique que le 500 de /api/profile ait pu
// survivre — il n'a pas échappé à un test, il n'y avait aucun test pour l'attraper.
@WebMvcTest(MainController.class)
@Import(SecurityConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class MainControllerTest {

    private static final String ISSUER = "http://localhost:8081/realms/demo-bank";

    @Autowired
    private MockMvc mockMvc;

    // Sans ce mock, le contexte tenterait de joindre Keycloak pour construire le décodeur.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    /**
     * Construit un Jwt à la main plutôt que de passer par jwt().jwt(builder -> ...) : le
     * post-processor part d'un jeton par défaut qui porte déjà un claim scope, impossible à
     * retirer ensuite. Or c'est précisément l'absence de claim qu'on veut pouvoir simuler.
     */
    private static Jwt.Builder jwtBuilder() {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("f2c1a0d4-0000-0000-0000-000000000001")
                .issuer(ISSUER)
                .claim("preferred_username", "andriy");
    }

    @Test
    void profile_shouldReturnAllClaims_whenTokenIsComplete() throws Exception {
        Jwt token = jwtBuilder()
                .claim("email", "andriy@test.com")
                .claim("scope", "profile email")
                .build();

        mockMvc.perform(get("/api/profile").with(jwt().jwt(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("f2c1a0d4-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$.issuer").value(ISSUER))
                .andExpect(jsonPath("$.username").value("andriy"))
                .andExpect(jsonPath("$.email").value("andriy@test.com"))
                .andExpect(jsonPath("$.scope").value("profile email"));
    }

    /**
     * Le test qui motive tout ce changement. Avec le Map.of d'origine, ce cas produisait un
     * 500 : Map.of refuse les valeurs nulles, et un token parfaitement valide peut ne porter
     * ni email ni scope (client sans ces scopes, ou mapper de claims modifié dans Keycloak).
     * Lancé contre l'ancienne implémentation, il DOIT échouer — sinon il ne prouve rien.
     */
    @Test
    void profile_shouldReturn200WithNulls_whenEmailAndScopeAreMissing() throws Exception {
        Jwt token = jwtBuilder().build();

        mockMvc.perform(get("/api/profile").with(jwt().jwt(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("andriy"))
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.scope").value(nullValue()));
    }

    @Test
    void profile_shouldReturn401_whenNoToken() throws Exception {
        mockMvc.perform(get("/api/profile"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void hello_shouldGreetTheAuthenticatedUser() throws Exception {
        mockMvc.perform(get("/api/hello").with(jwt().jwt(jwtBuilder().build())))
                .andExpect(status().isOk())
                .andExpect(content().string("Bonjour andriy"));
    }

    @Test
    void publicPing_shouldReturn200_withoutAuthentication() throws Exception {
        mockMvc.perform(get("/public/ping"))
                .andExpect(status().isOk())
                .andExpect(content().string("Public OK"));
    }
}
