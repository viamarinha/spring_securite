package com.viamarinha.security.support;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Faux serveur OIDC minimal : expose la découverte {@code .well-known/openid-configuration}
 * et le JWKS d'une paire RSA générée en mémoire, avec la même forme d'URL que le Keycloak
 * local (realm/.well-known/... et realm/protocol/openid-connect/certs).
 *
 * <p>Étape 2 du chantier docs/plan-testcontainers.md : ce serveur ne fait que publier la
 * clé <b>publique</b> — la signature des JWT de test se fait côté {@link JwtForger}, avec
 * la clé privée correspondante. {@code issuer-uri} pointé dessus permet à Spring de
 * dérouler exactement le même chemin qu'avec un vrai Keycloak (découverte OIDC, résolution
 * du jwks_uri, validation de signature, de {@code iss} et d'expiration).
 */
public final class LocalJwksServer implements AutoCloseable {

    private final HttpServer server;
    private final String issuer;

    private LocalJwksServer(HttpServer server, String issuer) {
        this.server = server;
        this.issuer = issuer;
    }

    public static LocalJwksServer start(RSAKey rsaKey, String realmPath) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            String issuer = "http://localhost:" + server.getAddress().getPort() + realmPath;

            String discoveryJson = """
                    {"issuer":"%s","jwks_uri":"%s/protocol/openid-connect/certs"}
                    """.formatted(issuer, issuer);
            String jwksJson = new JWKSet(rsaKey.toPublicJWK()).toString();

            server.createContext(realmPath + "/.well-known/openid-configuration",
                    exchange -> respondJson(exchange, discoveryJson));
            server.createContext(realmPath + "/protocol/openid-connect/certs",
                    exchange -> respondJson(exchange, jwksJson));
            server.setExecutor(null);
            server.start();

            return new LocalJwksServer(server, issuer);
        } catch (IOException e) {
            throw new IllegalStateException("Échec du démarrage du faux serveur JWKS", e);
        }
    }

    private static void respondJson(com.sun.net.httpserver.HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    public String issuer() {
        return issuer;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
