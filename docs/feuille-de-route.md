# Feuille de route — phases 2 à 4 en détail

> Sorti de CLAUDE.md le 2026-12-15. La liste courte des cases à cocher reste dans CLAUDE.md,
> qui fait foi pour l'état ; ce fichier garde les décisions et pièges propres à chaque phase.

## Phase 2 — CI, Docker, AWS
⚠️ **La CI passe avant la dockerisation**, contrairement à l'ordre initial de cette phase :
le job build+test n'a besoin d'aucun `Dockerfile` applicatif, seulement du démon Docker du
runner (pour Testcontainers). Seul le job *deploy* dépend de l'image. Enchaîner dans l'ordre
inverse retarderait le filet de sécurité sans aucune raison technique.

- [x] Workflow GitHub Actions **build + test** — `mvn verify` sur `ubuntu-latest`
  (`.github/workflows/build.yml`, vert au premier run le 2026-08-22, ~2 min)
  - déclencheurs : push sur `master`, `develop`, `feat/**`, `fix/**` + `workflow_dispatch`
  - Temurin 21, cache Maven, rapport JaCoCo en artefact
  - **aucun secret** : `mvn verify` tourne sans `DB_USERNAME`/`DB_PASSWORD` (vérifié le
    2026-08-18), et le realm de test est versionné sans secret
  - compter 4-6 min à froid, le pull de `keycloak:26.6.4` et `postgres:17` domine
  - → vérifie enfin l'hypothèse de la décision 3 de `docs/plan-testcontainers.md` : que la
    suite passe ailleurs que sur le poste de dev. À ce jour rien ne le prouve
- [x] **Dockeriser Spring Boot** (2026-08-27) — `Dockerfile` multi-stage, image 164 Mo
- [x] **Régler config réseau Keycloak** (2026-08-27) — `docker-compose.yml` +
      `application-docker.yml`, validés depuis un clone neuf
- [x] **Migrations Flyway** (2026-09-17) — ajouté à cette phase après coup : le profil
      `prod` était en `ddl-auto: validate` sans rien pour créer le schéma, donc le
      déploiement ne pouvait pas aboutir. Voir « Migrations Flyway »
- [ ] Déployer sur AWS — EC2 + compose + Caddy (voir « Démo AWS » dans « Chantier en cours »)
- [ ] Étendre le workflow au deploy — GitHub Actions → EC2 (SSM ou SSH), authentifié par
      **OIDC** : aucune clé d'accès AWS stockée dans les secrets GitHub

## Phase 2 bis — UI Angular (dépôt séparé)
⚠️ **Décision : deux dépôts, pas un monorepo** — en conditions réelles deux applications ne
partagent pas un dépôt. C'est ce qui rend `api/openapi.json` nécessaire : il est le contrat
qui traverse la frontière.

- [ ] Créer le dépôt Angular
- [ ] Client Keycloak public `angular-ui` (`redirectUris` sur `http://localhost:4200/*`,
      `webOrigins` sur `http://localhost:4200`) — **distinct** de `swagger-ui`, pour pouvoir
      révoquer ou auditer l'un sans l'autre
- [ ] Générer le client TS depuis `api/openapi.json` (`openapi-generator -g typescript-angular` ;
      son support officiel s'arrête à Angular 21.x, replier sur `ng-openapi` si besoin)
- [ ] `angular-auth-oidc-client` 22.x pour le flow PKCE
- [ ] ⚠️ **CORS dans `SecurityConfig`** — inutile jusqu'ici (Swagger UI est servi sur :8080 et
      appelle :8080, même origine), indispensable dès :4200. Piège à connaître : avec
      `.anyRequest().authenticated()` + STATELESS, le preflight `OPTIONS` ne porte pas
      d'`Authorization` et part en **401**, que le navigateur masque derrière une erreur CORS
      opaque. Il faut `.cors(...)` dans la chaîne pour que le `CorsFilter` précède
      l'`AuthorizationFilter`

## Phase 3 — IA Générative + RAG
⚠️ **Décision (2026-09-14) : `pgvector` sur PostgreSQL plutôt qu'Azure AI Search.** Coût :
Azure AI Search facture même au repos, PostgreSQL est déjà en place dans le projet (base
`demo_db`) et l'extension `pgvector` ajoute le stockage vectoriel sans nouveau service Azure.

- [ ] Intégrer **Amazon Bedrock** (remplace Azure OpenAI depuis la décision AWS du 2026-12-14)
- [ ] Activer `pgvector` sur le PostgreSQL existant, RAG dessus (remplace Azure AI Search)
- [ ] Endpoints IA dans le projet

## Phase 4 — Observabilité
- [ ] OpenTelemetry
- [ ] Traces + métriques sur **CloudWatch** (remplace Azure Monitor ; OpenTelemetry, lui, ne
      change pas : c'est précisément son intérêt)