# Projet : springsecurity

## Objectif
Devenir développeur backend moderne — projet démontrable couvrant :
Java 21 · Spring Boot 4 · AWS · IA générative (Amazon Bedrock)
RAG avec PostgreSQL + pgvector · Docker · GitHub Actions
OAuth2/OIDC (Keycloak) · OpenTelemetry · Déploiement Cloud

## Phase actuelle : Phase 2 — CI, Docker, AWS
Phase 1 terminée. Phase 2 à 4 items sur 6 : CI, dockerisation et Flyway faits. Restent le
déploiement AWS et le job *deploy*.

## Chantier en cours : démo AWS (`feat/demo-aws`, ouverte le 2026-12-14)
Objectif : un lien à envoyer au recruteur. **AWS au lieu d'Azure** (employeurs visés sur
AWS) ; les mentions d'Azure dans les docs sont historiques.
- EC2 t3.small en **`us-east-1`** (`ca-central-1` refusée par le plan gratuit), EBS 20 Go,
  Elastic IP, ~20 $/mois sur 120 $ de crédits. Compte membre d'une organisation, entrée par
  le rôle `AccountFullAccessRole` : **pas** d'utilisateur IAM à créer
- même compose + surcharge `docker-compose.aws.yml` + **Caddy** (HTTPS Let's Encrypt),
  noms `api.<IP>.sslip.io` / `auth.<IP>.sslip.io`. Security group : 80/443 publics, 22 restreint
- ⚠️ le HTTPS est **obligatoire** : sans contexte sécurisé, pas de `crypto.subtle`, donc pas
  de PKCE dans Swagger UI
- ✅ les 7 points « quitter localhost » sont faits et testés en local, HTTPS compris
- reste : créer l'instance, `.env` du serveur (`PUBLIC_DOMAIN`, `ANDRIY_PASSWORD`,
  `MARIE_PASSWORD`, `RECRUTEUR_PASSWORD`, `KC_ADMIN_PASSWORD`, `DB_USERNAME`, `DB_PASSWORD`),
  constater le certificat Let's Encrypt (seul point non testable en local), AWS Budgets à 10 $
- détail et vérifications : `docs/plan-aws.md`

## Stack technique
- Java 21, Spring Boot 4 (parent 4.1.0), Maven
- Spring Boot en Resource Server JWT (port 8080) ; Keycloak 26.6.4, realm `demo-bank`
- PostgreSQL 17, Spring Data JPA + HikariCP, Flyway 12.4.0 (`src/main/resources/db/migration`)
- MapStruct 1.6.3, Lombok (⚠️ ordre imposé dans annotationProcessorPaths :
  lombok → lombok-mapstruct-binding → mapstruct-processor)
- springdoc-openapi **3.1.0** (jamais une 3.0.x : Jackson 2 contre le Jackson 3 de Boot 4)
- Testcontainers 2.x, Cucumber, JaCoCo ; CI GitHub Actions (`.github/workflows/build.yml`)

## Lancer et tester
- `docker compose up -d --build` : tout le projet depuis un clone neuf. ⚠️ exclusif avec le
  Keycloak du poste (`docker stop keycloak` avant), les deux veulent le port 8081
- mode VS Code (profil `dev`) : suppose `postgres-local` sur 5433 et `keycloak` sur 8081,
  variables dans `.env` → `docs/environnement-dev.md`
- `mvn test` : tests unitaires, **sans** Docker. `mvn verify` : + `*IT`, **exige** Docker,
  produit le rapport JaCoCo (`target/site/jacoco/index.html`)
- un seul IT : `-Dit.test=<Classe> -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false`
  (jamais `-Dtest=`)
- régénérer le contrat : `mvn verify -Dopenapi.regenerate=true`
- comptes locaux : `andriy` / `password` (ADMIN, inclut USER) · `marie` / `password` (USER).
  Identifiants du Keycloak du poste dans `keycloak/dev-credentials.txt` (gitignoré)

## Conventions de code
- Tests : JUnit 5 + Mockito, couverture minimum 80 %
- Logs : SLF4J uniquement, jamais System.out
- Commits : conventional commits (feat:, fix:, refactor:, docs:)
- Pas de secrets dans le code ou les fichiers versionnés
- Git : `feat/*` ou `fix/*` → merge dans **`develop`** → push → CI verte → `merge --no-ff`
  dans `master`. Pas de PR (projet solo) : `develop` est le seul point où la CI passe avant
  master. Discipline, pas barrière mécanique

## Invariants — ne pas « finir le travail »
Ces choix ont l'air inachevés et sont délibérés. Le pourquoi est dans le fichier indiqué.
- `KeycloakRealmRolesIT` reste en **password grant** (PKCE non scriptable) → `src/test/CLAUDE.md`
- `BookRbacIT` garde **deux verts délibérés** ; `FlywaySchemaIT` un vert de contrôle → `src/test/CLAUDE.md`
- RBAC dans `SecurityConfig`, pas en `@PreAuthorize` ; **l'ordre des `requestMatchers` compte** → `src/main/CLAUDE.md`
- `/swagger-ui/**` et `/v3/api-docs/**` en `permitAll` (poule et œuf) ; coupés en prod, pas protégés → `src/main/CLAUDE.md`
- pas de `baseline-on-migrate` en prod ; profil `prod` sans valeur par défaut → `src/main/CLAUDE.md`
- pas d'`extends ResponseEntityExceptionHandler` ; erreurs de validation sous `$.errors` → `src/main/CLAUDE.md`
- 401/403 documentés **sans corps** dans le spec ; schéma `OAUTH2` et non `OPENIDCONNECT` → `src/main/CLAUDE.md`
- aucun test en `@ActiveProfiles` → `src/test/CLAUDE.md`
- `issuer-uri` et `jwk-set-uri` **dissociés** en conteneur (le piège de l'`iss`) → `docker/CLAUDE.md`
- `.dockerignore` en **liste blanche** ; aucun volume sur Keycloak dans le compose → `docker/CLAUDE.md`
- realm du compose **sans secret** et sans `spring-api-client` → `docker/CLAUDE.md`
- requête Postman `Get Token` supprimée, à ne pas réintroduire → `docs/environnement-dev.md`
- un client Keycloak par consommateur (`swagger-ui`, `postman`, futur `angular-ui`)

## Points d'attention critiques
- Boot 4 : pas de starter Flyway, il faut `spring-boot-flyway` sinon Flyway ne tourne **jamais**, en silence
- `-Djarmode=tools` (pas `layertools`) ; ENTRYPOINT = `JarLauncher` du jar éclaté
- `junit…lifecycle.default=per_class` : `@TestInstance(PER_METHOD)` avec Mockito, conteneurs en bloc statique
- `@Testcontainers` ne fonctionne pas sous le moteur Cucumber
- realm du poste importé en `IGNORE_EXISTING` : modifier le JSON n'a d'effet qu'après `docker rm`
- `@GeneratedValue(IDENTITY)` : le try/catch du 409 en dépend (SEQUENCE le casserait)
- `validate` ne vérifie pas les contraintes d'unicité (d'où le test sur `pg_constraint`)
- 401 = qui es-tu ? · 403 = as-tu le droit ? ; `hasRole("X")` teste `ROLE_X`
- ce qui est gitignoré (realm du poste, `.env`, identifiants) ne suit **pas** le clone

## Travail restant
- [ ] Déployer sur AWS — EC2 + compose + Caddy (voir « Chantier en cours »)
- [ ] Étendre le workflow au deploy — GitHub Actions → EC2 (SSM ou SSH), authentifié par
      **OIDC**, aucune clé AWS dans les secrets GitHub
- Phase 2 bis — UI Angular, **dépôt séparé** (`api/openapi.json` est le contrat) ; ⚠️ CORS à
  ajouter dans `SecurityConfig` ce jour-là
- Phase 3 — Amazon Bedrock + RAG sur `pgvector` (PostgreSQL existant)
- Phase 4 — OpenTelemetry, traces et métriques sur CloudWatch
- détail des phases : `docs/feuille-de-route.md`

## Où trouver le détail
Les CLAUDE.md de répertoire se chargent seuls quand on travaille dedans. Les autres
fichiers sont à lire à la demande. Chacun **fait foi pour son sujet** ; ce fichier-ci fait
foi pour l'état et la phase.

| Fichier | Contenu |
|---------|---------|
| `src/main/CLAUDE.md` | Spring Boot, RBAC, couche API, Flyway, OpenAPI, profils |
| `src/test/CLAUDE.md` | tests d'intégration, Cucumber, outillage, pièges JUnit |
| `docker/CLAUDE.md` | image, compose, piège de l'`iss`, realm du compose (⚠️ `Dockerfile` et compose sont à la racine) |
| `docs/plan-aws.md` | journal de la démo AWS, les 7 points vérifiés |
| `docs/environnement-dev.md` | conteneurs du poste, reconstruction, Keycloak, Postgres, Postman |
| `docs/feuille-de-route.md` | phases 2 à 4 en détail |
| `docs/historique.md` | chantiers terminés, travail déjà fait, genèse des points d'attention |
| `docs/plan-testcontainers.md`, `docs/plan-docker.md` | journaux de chantier : options écartées |

Fiches HTML (explications des mécanismes, publiées). ⚠️ Toujours modifier **le fichier**,
puis republier depuis ce chemin : republier d'ailleurs crée une seconde page.
- `docs/token-keycloak.html` → https://claude.ai/code/artifact/e37f26fe-81bc-4aa9-a29c-c8131e4195f1
- `docs/docker.html` → https://claude.ai/code/artifact/70ddef98-4196-4298-b7c1-f1e7119f6138
- `docs/projet.html` → https://claude.ai/artifact/MrDLxJz9k92a7nhScmXPnD
  (contient un **état**, section 10 : se périme à chaque case cochée)

## Commandes custom disponibles
- /security-review → review sécurité OAuth2/Keycloak/Spring
