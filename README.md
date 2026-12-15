# springsecurity

API REST sécurisée par **OAuth2/OIDC**, construite pour explorer en conditions réelles ce
qu'un *resource server* fait d'un JWT : le valider, en extraire des rôles, et refuser ce qui
doit l'être. Keycloak émet les tokens, Spring Boot les vérifie, PostgreSQL persiste.

**Java 21** · **Spring Boot 4** · **Spring Security** · **Keycloak 26** · **PostgreSQL 17**
· **Flyway** · **Testcontainers** · **Cucumber** · **OpenAPI** · **Docker** · **GitHub Actions**

> **In English** — A REST API secured with OAuth2/OIDC, built to explore what a *resource
> server* really does with a JWT: verify its signature against Keycloak's JWKS, map realm
> roles to Spring authorities, and enforce role-based access (401 vs 403). Swagger UI and
> Postman obtain tokens through `authorization_code + PKCE`. The test suite proves each
> claim against real infrastructure — Testcontainers PostgreSQL and Keycloak, RS256 tokens
> signed by a published *and* an unpublished key, an RBAC matrix in Gherkin, and an OpenAPI
> contract test that fails on drift. Schema managed by Flyway, CI on GitHub Actions, and
> `docker compose up` runs the whole stack from a fresh clone with no secret to provide.

---

## En images

**Swagger UI**, servi par l'application, avec le contrat OpenAPI versionné :

![Swagger UI](docs/images/swagger-ui.png)

**Authorize** ouvre un `authorization_code + PKCE` complet : la connexion se fait chez
Keycloak, jamais dans l'application.

![Page de connexion Keycloak](docs/images/keycloak-login.png)

**marie** (rôle USER) tente un `DELETE` : **403**, avec `insufficient_scope` dans
`WWW-Authenticate`. Son token est valide, mais son rôle ne suffit pas.

![DELETE refusé en 403](docs/images/rbac-403.png)

---

## Démarrage

```bash
git clone https://github.com/viamarinha/spring_securite.git
cd spring_securite
docker compose up -d --build
```

Rien d'autre : ni fichier à créer, ni secret à obtenir. Le realm Keycloak est versionné et
ne contient aucun secret — le projet n'a aucun client confidentiel, un resource server ne
s'authentifiant jamais comme client.

| | |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Keycloak | http://localhost:8081 (`admin` / `admin`) |

Comptes de test — mots de passe triviaux et assumés, tout est lié à `127.0.0.1` :

| Utilisateur | Mot de passe | Rôles |
|-------------|--------------|-------|
| `andriy` | `password` | ADMIN (composite : inclut USER) |
| `marie`  | `password` | USER |

Pour obtenir un token : bouton **Authorize** de Swagger UI, qui joue un
`authorization_code + PKCE` complet contre Keycloak.

---

## Ce que le projet démontre

**Resource server JWT.** L'application ne connaît aucun mot de passe. Elle valide la
signature du token contre le JWKS de Keycloak, vérifie l'émetteur et l'expiration, et
traduit `realm_access.roles` en authorities Spring — sans perdre les `SCOPE_*` du converter
par défaut.

**RBAC déclaratif**, porté par `SecurityConfig` plutôt que par des `@PreAuthorize` :

| Méthode | Chemin | Rôle requis |
|---------|--------|-------------|
| GET  | `/api/books/**` | USER |
| POST | `/api/books`    | USER |
| PUT  | `/api/books/**` | ADMIN |
| DELETE | `/api/books/**` | ADMIN |

L'ordre des règles est signifiant : PUT et DELETE sont déclarés avant le GET plus large,
sinon un `hasRole("USER")` placé en premier laisserait passer les suppressions.

**401 et 403 ne sont pas la même chose** — « qui es-tu ? » contre « as-tu le droit ? ». Le
couple le plus parlant du projet : `DELETE /api/books/1` renvoie **403** à marie et **404**
à andriy. La première est arrêtée par le filtre d'autorisation ; le second le franchit et
atteint un contrôleur qui ne trouve rien.

**PKCE partout.** Keycloak refuse toute demande d'autorisation sans `code_challenge_method`,
et les redirect URIs sont restreintes. Chaque consommateur a son propre client public
(`swagger-ui`, `postman`) pour pouvoir en révoquer un sans toucher aux autres.

**Erreurs uniformes** en `ProblemDetail` (RFC 7807) : 400 validation · 404 introuvable ·
409 ISBN dupliqué.

**Contrat OpenAPI versionné** dans `api/openapi.json`, avec un test qui échoue si le spec
généré diverge du fichier commité. Le contrat n'est donc pas une documentation qu'on espère
à jour.

---

## Tests

```bash
mvn test     # tests unitaires, sans Docker
mvn verify   # + tests d'intégration (démarre Postgres et Keycloak)
```

Ce qui distingue cette suite, ce n'est pas son pourcentage de couverture — c'est ce que
chaque test *prouve* :

- **`BookRbacIT` détient deux clés RSA, dont une n'est jamais publiée dans le JWKS.** Elle
  forge un token aux claims parfaits mais signé par une clé inconnue. Sans ce cas, rien ne
  distingue « la signature est vérifiée » de « le contenu du token est cru sur parole ».
- **La classe garde aussi deux verts délibérés.** Sans eux elle ne contiendrait que des
  échecs attendus, et un JWKS jamais joint la laisserait verte, tous les cas tombant en 401
  pour la mauvaise raison.
- **`KeycloakRealmRolesIT` démarre un vrai Keycloak** pour vérifier que le realm *émet* bien
  les rôles attendus. Les JWT forgés testent le code contre *notre idée* de ce que Keycloak
  produit ; celui-ci teste l'idée elle-même.
- **`BookIsbnUniquenessIT` traverse la vraie chaîne** PostgreSQL 23505 → Hibernate →
  Spring Data, au lieu de simuler l'exception avec un mock.
- **La matrice RBAC est en Gherkin** (`BookRbacCucumberIT`) : ajouter une règle, c'est
  ajouter une ligne au tableau d'exemples.

---

## Deux façons de lancer

| | Pour quoi |
|---|---|
| `docker compose up` | tout voir tourner, depuis un clone neuf |
| VS Code, profil `dev` | développer — l'application hors conteneur, Postgres et Keycloak dedans |

Le mode VS Code demande de reconstruire l'environnement local (conteneurs, `.env`) :
la procédure est dans `docs/environnement-dev.md`.

⚠️ Les deux sont **exclusifs** : Keycloak doit occuper le port 8081 dans les deux cas.

---

## Structure

```
src/main/java/com/viamarinha/security/
  config/      SecurityConfig, KeycloakRealmRoleConverter, OpenApiConfig
  controller/  MainController, BookController
  service/     BookServiceImpl
  repository/  BookRepository
  dto/         BookRequest, BookResponse, ProfileResponse (records)
  mapper/      BookMapper (MapStruct)
api/openapi.json          le contrat, versionné
docker/keycloak/          le realm du compose, sans secret
src/main/resources/db/migration/   le schéma, versionné par Flyway
docs/                     journaux de chantier et fiches de référence
```

---

## Documentation

- **`CLAUDE.md`** — l'état du projet, ses invariants et l'index de la documentation
  détaillée (CLAUDE.md de répertoire, `docs/*.md`). Fait foi pour l'état.
- **`docs/token-keycloak.html`** — fiche de référence sur les tokens, Keycloak et PKCE :
  anatomie d'un JWT, validation, 401 vs 403, d'où vient la page de login.
- **`docs/docker.html`** — les mécanismes de la dockerisation : couches d'image, réseau
  compose, le piège de l'`iss` et la dissociation `issuer-uri` / `jwk-set-uri`.
- **`docs/projet.html`** — la carte du projet : trajet d'une requête, carte du code, ce que
  prouve chaque test.
- **`docs/plan-testcontainers.md`** et **`docs/plan-docker.md`** — journaux de chantier. Ils
  gardent le rationnel des options écartées et les affirmations que chaque chantier a
  lui-même démenties en cours de route.

---

## Licence

MIT — voir [`LICENSE`](LICENSE).
