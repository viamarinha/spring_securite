# Projet : springsecurity

## Objectif
Devenir développeur backend moderne — projet démontrable couvrant :
Java 21 · Spring Boot 4 · AWS · IA générative (Amazon Bedrock)
RAG avec PostgreSQL + pgvector · Docker · GitHub Actions
OAuth2/OIDC (Keycloak) · OpenTelemetry · Déploiement Cloud

## Phase actuelle : Phase 2 — CI, Docker, AWS
→ Phase 1 terminée (toutes les cases cochées). Phase 2 à 4 items sur 6 : CI,
  dockerisation et Flyway faits, restent le job *deploy* et le déploiement AWS.

## Chantier en cours
☁️ **Décision (2026-12-14) : AWS au lieu d'Azure.** Les employeurs visés (assurance au
Québec : Intact, Beneva) sont sur AWS. La bascule ne touche **aucune ligne de code** : le
projet n'utilisait encore aucun service Azure, tout est conteneurisé et configuré par
l'environnement. Seuls changent les phases 2 (déploiement), 3 (Bedrock au lieu d'Azure
OpenAI) et 4 (CloudWatch au lieu d'Azure Monitor). pgvector reste : la décision du
2026-09-14 était déjà indépendante du cloud. Les mentions d'Azure plus bas dans ce fichier
sont **historiques** (raisons d'un choix passé) et restent telles quelles.

🚀 **Démo AWS — branche `feat/demo-aws`, ouverte le 2026-12-14.** Objectif : un lien à
envoyer au recruteur. Architecture la moins chère, ~20 $/mois payés par les 120 $ de crédits :
- **EC2 t3.small** (2 vCPU, 2 Go + 2 Go de swap) en **`us-east-1`** (Virginie du Nord),
  disque EBS 20 Go, **Elastic IP** pour une URL stable
  → ⚠️ `ca-central-1` (Montréal) était prévue, mais le **plan gratuit** du compte ne permet
     pas de la sélectionner (constaté le 2026-12-14). Sans effet pour une démo aux données
     fictives ; un vrai déploiement avec des données québécoises (Loi 25) l'exigerait
- **le compte n'est pas un compte classique** : « New Project » est un compte membre d'une
  organisation gérée par AWS, où l'on entre par le rôle `AccountFullAccessRole` depuis l'ID de
  créateur AWS (MFA déjà actif). Donc **pas** d'utilisateur IAM à créer, ni de MFA root à
  poser. Une limite de dépenses est déjà appliquée (`AWSServiceRoleForBudgetsSpendLimitMember`).
  Crédits : 120 $, 180 jours au 2026-12-14
- le **même compose**, plus une surcharge `docker-compose.aws.yml` et un service **Caddy**
  (HTTPS Let's Encrypt automatique) ; noms `api.<IP>.sslip.io` / `auth.<IP>.sslip.io`
- security group : 80/443 publics, 22 restreint à une IP (ou SSM Session Manager)
- ⚠️ **le HTTPS est obligatoire** et non cosmétique : sans contexte sécurisé, le navigateur
  n'expose pas `crypto.subtle` et le PKCE de Swagger UI échoue
- écartés pour une démo : RDS, ALB, NAT Gateway, EKS (15 à 75 $/mois chacun) ; ECS Fargate
  + RDS reste la cible « entreprise » possible plus tard, avec la même image
- compte : **AWS Budgets** avec alerte à 10 $ (MFA et accès déjà couverts, voir plus haut)

Ce qui doit quitter `localhost` (état au 2026-12-14) :
1. ✅ `KC_HOSTNAME` → URL publique de Keycloak, plus `KC_PROXY_HEADERS: xforwarded`, dans
   `docker-compose.aws.yml` (surcharge). `PUBLIC_DOMAIN` vient du `.env` du serveur, et `:?`
   fait échouer le démarrage s'il manque — vérifié par `docker compose config`
2. ✅ `issuer-uri` → `https://auth.${PUBLIC_DOMAIN}/realms/demo-bank`, par la variable
   `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUERURI` dans `docker-compose.aws.yml`.
   **Aucune modification** d'`application-docker.yml` ni du Java : la variable d'environnement
   l'emporte sur le YAML. `jwk-set-uri` reste `keycloak:8080` (même dissociation que pour le
   piège de l'`iss`)
   → vérifié le 2026-12-14 sur la pile complète, avec un faux domaine : l'app voit la
      variable, Keycloak annonce le même `issuer`, le JWKS interne répond 200, et les URL
      `/auth` et `/token` du spec OpenAPI **suivent seules** (`app.openapi.oidc-issuer-uri`
      se réfère à la propriété surchargée)
   → ✅ **prouvé avec de vrais tokens** (point 5) : un login PKCE simulé produit des tokens
      `iss = https://auth.<domaine>/…`, que Spring accepte
3. ✅ `servers` d'`OpenApiConfig` configurable : `app.openapi.server-url` et
   `server-description`, **`localhost:8080` / « Développement local » par défaut** dans
   `application.yml`, surchargés par `APP_OPENAPI_SERVERURL` / `APP_OPENAPI_SERVERDESCRIPTION`
   dans `docker-compose.aws.yml` — sinon *Execute* dans Swagger appelle le poste du visiteur
   → vérifié le 2026-12-14 : `OpenApiContractIT` vert (3/3) **sans régénérer**
      `api/openapi.json` ; pile AWS → `https://api.<domaine>` « Démo AWS », pile locale →
      `http://localhost:8080` « Développement local »
4. ✅ `redirectUris` / `webOrigins` de `swagger-ui` sur l'URL publique — **pas de variante
   du realm** : `docker/keycloak/demo-bank-realm.json` porte `${SWAGGER_UI_ORIGIN:http://localhost:8080}`,
   que **Keycloak** substitue à l'import (variable d'environnement, défaut après `:`).
   `docker-compose.aws.yml` pose `SWAGGER_UI_ORIGIN` sur le service keycloak. Un seul fichier
   pour les deux environnements : deux copies divergeraient
   → vérifié le 2026-12-14 dans les deux sens. Local : localhost → 200 + CORS, URL publique →
      400. AWS : localhost → 400, URL publique → 200 + CORS. Le 400 prouve que la valeur
      par défaut est bien **remplacée**, et non ajoutée
   → ⚠️ c'est Keycloak qui substitue, pas compose : compose n'interpole jamais le contenu
      d'un fichier monté. Le realm n'est versionné qu'avec la syntaxe Keycloak `${VAR:défaut}`
   → aucun test n'utilise ce realm (`KeycloakRealmRolesIT` a le sien, sous `src/test`)
5. ✅ comptes : mots de passe en `${ANDRIY_PASSWORD:password}`, `${MARIE_PASSWORD:password}`,
   `${RECRUTEUR_PASSWORD:password}` dans le realm (même substitution Keycloak qu'au point 4),
   et nouveau compte **`recruteur`** en USER seul — celui que l'on communique. En local, rien
   ne change (`password` partout). `docker-compose.aws.yml` les rend **obligatoires** (`:?`) :
   oublier l'un fait échouer le démarrage plutôt que de publier un ADMIN en `password`
   → vérifié le 2026-12-14 par un login authorization_code + PKCE **simulé** (page Keycloak,
      formulaire, échange du code avec le `code_verifier`), mode local et mode AWS :
      | Mode AWS (mots de passe de test) | Résultat |
      |---|---|
      | andriy / marie / recruteur, bon mot de passe | token, rôles `[ADMIN, USER]` / `[USER]` / `[USER]` |
      | les trois avec `password` | refusé |
      | `GET /api/books` sans token · recruteur | 401 · 200 |
      | `POST /api/books` recruteur | 201 |
      | `DELETE /api/books/999999` recruteur · andriy | **403 · 404** |
   → le couple 403 / 404 du 2026-08-25 se rejoue donc à l'identique avec l'émetteur public
   → ⚠️ ce test a laissé un livre « Test AWS » dans le volume `postgres-data` du compose local
6. ✅ console admin Keycloak : `KC_ADMIN_PASSWORD` **obligatoire** dans la surcharge **et**
   `/admin` (console + API d'admin) fermé en 403 par Caddy. Pour administrer : tunnel SSH
   vers `127.0.0.1:8081`, que le compose de base ne publie qu'en local
   → **Caddy 2.11** ajouté à `docker-compose.aws.yml`, configuration dans
      `docker/caddy/Caddyfile` : `api.<domaine>` → `app:8080` (la racine redirige vers
      Swagger UI), `auth.<domaine>` → `keycloak:8080`. Seul service publié sur `0.0.0.0`
      (80 et 443) ; volume `caddy-data` **indispensable** (certificats, sinon limite Let's
      Encrypt de 5 certificats identiques par semaine)
   → ✅ **toute la chaîne HTTPS testée en local** le 2026-12-14 avec `PUBLIC_DOMAIN=localhost` :
      pour les noms `*.localhost`, Caddy émet ses propres certificats (CA interne), sans
      Let's Encrypt. Résultats : HTTP → 308 HTTPS ; `/` → 302 Swagger UI ; `issuer` et
      `action` du formulaire de login en `https://auth.localhost` (donc `X-Forwarded-*` bien
      pris en compte) ; `/admin/` et `/admin/realms/…` → 403 ; recruteur via Caddy → GET 200,
      DELETE 403 ; `admin/admin` refusé, le mot de passe fourni accepté
   → seul point non testable en local : l'obtention du certificat **Let's Encrypt**, qui
      exige un nom public et le port 80 ouvert — à constater sur EC2
   → `.env` du serveur : `PUBLIC_DOMAIN`, `ANDRIY_PASSWORD`, `MARIE_PASSWORD`,
      `RECRUTEUR_PASSWORD`, `KC_ADMIN_PASSWORD`, plus `DB_USERNAME` / `DB_PASSWORD`
7. ✅ dépôt GitHub **public** — vérifié le 2026-12-14 (`gh repo view` → `PUBLIC`, page accessible sans connexion)

🌐 **Préparation de la publication — 2026-12-10.** LICENSE MIT, résumé anglais et captures
(`docs/images/`) dans le README, historique nettoyé (voir « Points d'attention critiques »),
dépôt recréé sur GitHub. Les deux défauts visibles au premier clic sont corrigés (branche
`fix/openapi-contrat`, voir « OpenAPI / Swagger UI ») : fenêtre *Authorize* réduite au seul
flow PKCE, et codes de réponse réels dans le contrat. ✅ Dépôt passé en public (constaté le 2026-12-14).

✅ **Migrations Flyway — terminées le 2026-09-17** (branche `feat/flyway`). Le schéma passe
d'Hibernate à `db/migration`, `ddl-auto: validate` partout. Débloque le déploiement Azure,
qui aurait échoué au premier démarrage. Détail dans la section « Migrations Flyway ».

✅ **Dockerisation — terminée le 2026-08-27** (5 étapes). `git clone && docker compose up`
suffit désormais à lancer le projet entier. Jusque-là **personne d'autre que ce poste ne
pouvait le démarrer** : le realm, ses identifiants et `.env` sont gitignorés, et la
procédure de « Reconstruire l'environnement de dev » exige des mots de passe absents du
clone. Détail dans la section « Docker & compose » et dans `docs/plan-docker.md`.

✅ **Profils Spring dev/prod + lancement VS Code — terminé le 2026-08-25.** `application.yml`
ne décrivait qu'un seul environnement, valeurs de dev en dur. Découpé en commun / `-dev` /
`-prod`, profil `dev` actif par défaut. Détail dans la section « Profils Spring & lancement ».

✅ **Chantier OpenAPI + Swagger UI en client PKCE — terminé le 2026-08-24.** Prépare l'API
à recevoir l'UI Angular (qui vivra dans un **dépôt séparé**), sans écrire de front : le
contrat OpenAPI est versionné dans `api/openapi.json`, et Swagger UI devient le premier
client `authorization_code + PKCE` du projet. Détail des 4 étapes plus bas.

✅ Chantier Testcontainers terminé le 2026-08-22 (4 étapes) + CI GitHub Actions.
`docs/plan-testcontainers.md` est **conservé** malgré sa mention « jetable » d'origine :
ses décisions durables sont remontées ici, mais lui seul garde le rationnel des options
écartées et les deux affirmations que le chantier a démenties en cours de route.
En cas de divergence entre les fichiers, **CLAUDE.md fait foi**.
Même statut pour `docs/plan-docker.md` (2026-08-27) : lui seul garde les options écartées
(buildpacks, Jib) et les affirmations que le chantier a démenties en cours de route.

📄 **`docs/token-keycloak.html` (2026-08-27)** — fiche de référence sur les tokens, Keycloak
et PKCE : anatomie d'un JWT, validation par le resource server, 401 vs 403, séquence du flow.
**Section 07 ajoutée le 2026-08-27** — d'où vient la page de login : les trois processus du
poste, la dérivation des trois adresses OIDC depuis l'unique `issuer-uri`, et le trajet du
clic *Authorize* rapporté fichier par fichier.
Ce n'est **pas** un journal de chantier comme `docs/plan-testcontainers.md` mais une
explication des mécanismes : elle ne se périme que si les mécanismes changent. Le HTML est
autonome (ouvrable tel quel) et aussi publié sur
https://claude.ai/code/artifact/e37f26fe-81bc-4aa9-a29c-c8131e4195f1
→ ⚠️ mettre à jour **le fichier**, puis republier : republier depuis un autre chemin
   créerait une seconde page au lieu de mettre celle-ci à jour

📄 **`docs/docker.html` (2026-08-28)** — seconde fiche de la série, sur les mécanismes de la
dockerisation : image et couches (cache, cascade d'invalidation, jar éclaté), contexte de
build et `.dockerignore` en liste blanche, réseau compose (`localhost` = le conteneur, DNS de
service, ports publiés), **le piège de l'`iss`** et la dissociation `issuer-uri` /
`jwk-set-uri`, healthchecks et `service_healthy`, realm sans secret par construction.
Même statut que la fiche tokens : explication des mécanismes, pas journal de chantier — le
journal reste `docs/plan-docker.md`, l'état reste ici. Autonome et publiée sur
https://claude.ai/code/artifact/70ddef98-4196-4298-b7c1-f1e7119f6138
→ ⚠️ même règle : mettre à jour **le fichier** `docs/docker.html`, puis republier
→ elle réutilise le système visuel de `docs/token-keycloak.html` (tokens CSS, classes
   `.note piege/preuve/retenir`, `.tree`) : les deux fiches forment une collection

📄 **`docs/projet.html` (2026-10-29)** — troisième fiche, « La carte du projet » : vue
d'ensemble pour reprendre le projet après une pause. Les trois processus, le trajet d'une
requête de `SecurityConfig` à PostgreSQL (sorties 401 / 403 / ProblemDetail), la carte du
code, les endpoints, les profils, Flyway, ce que prouve chaque test, le cycle de livraison
et les phases. Publiée sur https://claude.ai/artifact/MrDLxJz9k92a7nhScmXPnD
→ ⚠️ même règle : mettre à jour **le fichier**, puis republier depuis ce chemin
→ contrairement aux deux autres, elle contient un **état** (section 10, les phases) : elle se
   périme à chaque case cochée. CLAUDE.md fait foi

✅ **Point bloquant du 2026-08-24 clos le 2026-08-25** — le mot de passe de `andriy` est
`password`. L'explication n'est ni un changement ni une erreur de note : **l'environnement
où ce mot de passe vivait n'existe plus**. Le projet a changé de machine (Linux Mint), et
sur celle-ci `docker ps -a` ne montrait aucun conteneur, `docker volume ls` aucun volume.
Le realm a donc été reconstruit de zéro, et le mot de passe posé délibérément.
→ leçon durable : ce qui est gitignoré (le realm, ses secrets, `.env`) **ne suit pas le
   clone**. Un poste neuf n'hérite que du code. D'où la section « Reconstruire
   l'environnement de dev » plus bas.

## Stack technique
- Java 21, Spring Boot 4, Maven
- Keycloak local Docker → http://localhost:8081
- Realm applicatif : demo-bank (≠ realm master)
- Client OIDC : spring-api-client (confidentiel, client_secret requis)
- Spring Boot en Resource Server JWT (port 8080)
- PostgreSQL 17 via Docker → localhost:5433 (base demo_db)
- `docker compose up` monte l'ensemble (app + Postgres + Keycloak) — voir « Docker & compose »
- Spring Data JPA + HikariCP
- Flyway 12.4.0 pour le schéma (`src/main/resources/db/migration`) — voir « Migrations Flyway »
- MapStruct 1.6.3 pour le mapping entité ↔ DTO (processeur d'annotations)
- Lombok (⚠️ ordre imposé dans annotationProcessorPaths :
  lombok → lombok-mapstruct-binding → mapstruct-processor)

## État Keycloak
- ✅ Keycloak tourne via Docker sur port 8081
- ✅ Realm demo-bank créé et fonctionnel
- ✅ Endpoint OIDC vérifié : http://localhost:8081/realms/demo-bank/.well-known/openid-configuration
- ✅ Client spring-api-client configuré (Standard flow + Direct access grants)
- ✅ Utilisateurs test : `andriy` / `password` (ADMIN) · `marie` / `password` (USER)
  → posés par le realm reconstruit le 2026-08-25, donc **certains** cette fois.
     Triviaux et assumés : realm local, jamais exposé
  → tous les identifiants du Keycloak local sont dans `keycloak/dev-credentials.txt`
     (gitignoré, `chmod 600`) : console admin, les deux utilisateurs, le client_secret
- ✅ Password grant vérifié (HTTP 200, access_token + refresh_token OK)
- ✅ **Compte admin durci (2026-08-25)** — plus d'`admin/admin` : mot de passe aléatoire de
  24 caractères, posé via `KC_BOOTSTRAP_ADMIN_PASSWORD` au lancement du conteneur
  → ⚠️ `KC_BOOTSTRAP_ADMIN_*` et non `KEYCLOAK_ADMIN_*` : les seconds sont dépréciés en 26.x
- ✅ **redirect URIs restreintes (2026-08-24)** — le `*` a disparu des deux clients :
  · `swagger-ui` → `http://localhost:8080/swagger-ui/oauth2-redirect.html`
  · `spring-api-client` → `http://localhost:8080/login/oauth2/code/*`, `webOrigins` sur :8080
  → contre-épreuve faite : une `redirect_uri` non déclarée est rejetée en **400** par
     l'endpoint d'autorisation, celle déclarée est acceptée
  → ⚠️ **le « 302 » noté ici le 2026-08-24 était mal lu** (rectifié le 2026-08-25) : c'était
     une redirection d'**erreur** vers le callback, `error=invalid_request&
     error_description=Missing+parameter:+code_challenge_method`. En OAuth2 c'est le
     comportement normal — une fois la `redirect_uri` validée, les erreurs repartent *vers
     elle* plutôt qu'en HTTP. Ce 302 prouvait donc bien que l'URI était acceptée, mais
     **pas** que la requête était valide. Une requête réellement valide (avec
     `code_challenge` + `code_challenge_method`) renvoie **200**, la page de login
  → conséquence utile : ce même test prouve que **PKCE est obligatoire**, Keycloak refusant
     une demande d'autorisation sans `code_challenge_method`
  → sans effet sur le password grant, qui ne consulte jamais les redirect URIs
- ✅ **Client `swagger-ui`** : public (`publicClient: true`), standard flow seul,
  `directAccessGrants` désactivé, attribut `pkce.code.challenge.method = S256`
  → contre-épreuve faite le 2026-08-25 : un password grant sur ce client est refusé en
     `unauthorized_client — Client not allowed for direct access grants`
  → il n'est **plus créé à la main** : il fait partie de `keycloak/demo-bank-realm.json`,
     importé au démarrage du conteneur. Le fichier reste gitignoré (il porte le secret du
     client confidentiel), mais il est désormais reproductible
- ✅ **Client `postman` (2026-08-25)** : public, standard flow seul, `directAccessGrants`
  désactivé, PKCE `S256`, unique redirect URI `https://oauth.pstmn.io/v1/callback`
  → **distinct de `swagger-ui`**, par la même logique que le futur `angular-ui` : un client
     par consommateur, pour pouvoir en révoquer ou en auditer un sans toucher aux autres
  → créé par l'API d'admin **et** ajouté à `keycloak/demo-bank-realm.json`. L'import étant
     en `IGNORE_EXISTING`, ajouter le client au seul fichier n'aurait rien changé au realm
     déjà en place
- ✅ Rôles realm USER et ADMIN créés (2026-08-18)
  → **ADMIN est un rôle composite qui inclut USER** : un administrateur porte donc
     les deux rôles dans `realm_access.roles`, et passe les règles `hasRole("USER")`
- ✅ Utilisateurs de test : andriy → ADMIN (donc USER aussi) · marie → USER seul
  → marie sert précisément à vérifier les 403 sur PUT/DELETE
- ✅ `keycloak/demo-bank-realm.json` — **le realm de dev complet** : rôles, composite,
  les deux utilisateurs, les deux clients. Monté en lecture seule dans le conteneur et
  importé par `--import-realm` au démarrage
  → **gitignoré** (`keycloak/*.json`) : il contient le client_secret en clair
  → ⚠️ conséquence directe : un clone neuf ne l'a pas. Voir « Reconstruire l'environnement »
  → ⚠️ import en stratégie `IGNORE_EXISTING` : modifier ce fichier et redémarrer le conteneur
     **ne change rien** si le realm existe déjà. Il faut un `docker rm` du conteneur

## État Spring Boot
- ✅ issuer-uri configuré : http://localhost:8081/realms/demo-bank
- ✅ SecurityConfig : CSRF/formLogin/httpBasic désactivés, STATELESS
- ✅ /public/** permit all, anyRequest authenticated
- ✅ Endpoints : GET /public/ping · GET /api/profile · GET /api/hello
- ✅ CRUD livres : GET/POST /api/books · GET/PUT/DELETE /api/books/{id}
- ✅ Démarrage vérifié (2026-08-16) : /public/ping → 200, /api/profile sans token → 401
- ✅ Indentation YAML corrigée (le bloc datasource était sous logging au lieu de spring)
- ✅ Identifiants DB externalisés : `${DB_USERNAME}` / `${DB_PASSWORD}` (2026-08-18)
  → les définir dans l'environnement avant `mvn spring-boot:run`, sinon échec au démarrage
  → depuis le 2026-08-25, un lancement par VS Code les lit dans `.env` (section « Profils
     Spring & lancement »)
- ✅ **Profils `dev` / `prod`** (2026-08-25) : `application.yml` ne porte plus que le commun,
  l'issuer-uri et la datasource vivent dans `application-dev.yml` / `application-prod.yml`
- ✅ `KeycloakRealmRoleConverter` + `JwtAuthenticationConverter` (2026-08-18)
  → mappe `realm_access.roles` en authorities `ROLE_*`, **sans perdre** les `SCOPE_*`
     produits par le `JwtGrantedAuthoritiesConverter` par défaut
- ✅ RBAC actif sur /api/books (voir la section dédiée ci-dessous)
- ✅ springdoc-openapi 3.1.0 → Swagger UI sur http://localhost:8080/swagger-ui.html
  et spec sur /v3/api-docs (2026-08-24, voir la section OpenAPI)

## RBAC (2026-08-18)
- Règles portées par `SecurityConfig`, **pas** par des `@PreAuthorize` :

  | Méthode | Chemin            | Rôle requis |
  |---------|-------------------|-------------|
  | GET     | /api/books/**     | USER        |
  | POST    | /api/books        | USER        |
  | PUT     | /api/books/**     | ADMIN       |
  | DELETE  | /api/books/**     | ADMIN       |

- ⚠️ **L'ordre des `requestMatchers` est signifiant** : la première règle qui matche
  gagne. PUT/DELETE sont déclarés avant le GET plus large, sinon un `hasRole("USER")`
  placé en premier laisserait passer les suppressions
- ⚠️ Le préfixe `ROLE_` est ajouté par le converter : `hasRole("ADMIN")` teste en
  réalité l'authority `ROLE_ADMIN`. Utiliser `hasAuthority("ADMIN")` échouerait
- ⚠️ Ne pas confondre **401** (pas de token / token invalide → qui es-tu ?) et
  **403** (token valide mais rôle insuffisant → as-tu le droit ?)
- ⚠️ `POST` est matché sur `/api/books` sans `/**` : un `POST /api/books/1` retomberait
  sur `.anyRequest().authenticated()`. Sans effet réel (aucun handler ne répond à cette
  route), mais l'asymétrie est à garder en tête si un sous-chemin POST est ajouté
- ⚠️ Le claim `realm_access` reste du JSON arbitraire : le converter ne suppose jamais
  le type et retourne les seuls `SCOPE_*` si `roles` n'est pas une collection
  (un claim malformé ne doit pas casser l'authentification)

## Couche API (2026-08-18)
- ✅ DTOs `BookRequest` / `BookResponse` (records) — l'entité JPA n'est plus exposée
  → `BookRequest` n'a **pas** de champ `id` : empêche le mass assignment, où un POST
     avec un id existant déclenchait un merge JPA (écrasement au lieu de création)
- ✅ `BookMapper` MapStruct (`componentModel = "spring"`), impl générée dans
  target/generated-sources/annotations → injecté comme un bean normal
- ✅ Le mapping se fait dans le **contrôleur** ; le service continue de manipuler `Book`
- ✅ GlobalExceptionHandler : 404 (BookNotFoundException) · 400 (validation)
  · 409 (DuplicateIsbnException, sur create et update)
- ✅ **Toutes les erreurs sortent en `ProblemDetail`** (RFC 7807, `application/problem+json`)
  depuis le 2026-08-24. Avant, l'API renvoyait trois formes distinctes : `String` pour 404,
  `String` pour 409, `Map<String,String>` pour 400
  → ⚠️ **collision de sens sur `title`** : les erreurs de validation sont nichées sous
     `$.errors.title` et non à la racine, car en RFC 7807 `$.title` est le libellé de
     l'erreur (« Requête invalide »). À la racine, l'erreur sur le champ `title` d'un livre
     l'écraserait. `BookControllerTest` assert désormais **les deux** pour verrouiller ça
  → volontairement **pas** d'`extends ResponseEntityExceptionHandler` : cette classe de base
     reprendrait la main sur `MethodArgumentNotValidException` et une vingtaine d'autres
- ✅ `ProfileResponse` (record) remplace le `Map<String,Object>` de `/api/profile`
- ⚠️ Les `@NotBlank` sont **dupliqués** entre l'entité `Book` et `BookRequest`
  → volontaire (filet de sécurité côté persistance), mais à trancher un jour
- ⚠️ Piège : deux classes distinctes nommées `ConstraintViolationException`
  → `jakarta.validation...` (Bean Validation) vs `org.hibernate.exception...` (SQL)
  → le service intercepte en réalité `org.springframework.dao.DataIntegrityViolationException`

## État PostgreSQL
- ✅ Conteneur Docker postgres-local (image postgres:17) → port hôte **5433**
- ✅ Base demo_db · utilisateur demo · volume de données persistant
- ✅ spring-boot-starter-data-jpa ajouté au pom.xml (HikariCP + Hibernate)
- ✅ Connexion validée : HikariPool-1 - Added connection PgConnection
- ⚠️ **Le port 5432 est occupé par un service Windows natif `postgresql-x64-13`**
  → il masque le conteneur Docker et provoque un faux « authentification échouée
     pour l'utilisateur demo » (c'est le PG 13 qui répond, il n'a pas ce rôle)
  → d'où le choix du port 5433 ; ne pas revenir à 5432
  → ⚠️ **spécifique à l'ancien poste Windows** : sur la machine Linux (2026-08-25) 5432 est
     libre. Le projet reste néanmoins sur **5433**, qui est ce que référence
     `application-dev.yml` — changer pour un gain nul créerait une divergence de plus
- ✅ Conteneur recréé le 2026-08-25 sur la machine Linux, avec `--restart unless-stopped`
  (il repart au boot) et un mot de passe aléatoire stocké dans `.env`
- ✅ Entité `Book` (books) + `BookRepository extends JpaRepository<Book, Long>`
- ✅ **Le schéma vient de Flyway depuis le 2026-09-17**, plus d'Hibernate : `ddl-auto: validate`
  dans les trois profils. Voir la section « Migrations Flyway »
- ⚠️ `Book.isbn` porte `@Column(unique = true)` : un doublon remonte en
  PSQLException 23505 → Hibernate ConstraintViolationException →
  Spring DataIntegrityViolationException, traduite en 409 par le service
- ⚠️ `@GeneratedValue(IDENTITY)` → Hibernate exécute l'INSERT dès `save()` et non au
  commit, donc un try/catch autour de `save()` capture bien la violation.
  En passant à SEQUENCE, l'exception partirait au commit et ce catch deviendrait inopérant

## Migrations Flyway (2026-09-17)
- Le schéma n'est plus généré par Hibernate : il est décrit par
  `src/main/resources/db/migration/V1__create_books_table.sql`, versionné.
  `ddl-auto: validate` dans les **trois** profils — Hibernate ne crée ni ne modifie plus
  rien, il vérifie au démarrage que les entités et les tables concordent
- ⚠️ **Pourquoi ce chantier passait avant le déploiement Azure**, et non après : le profil
  `prod` était déjà en `validate` et rien ne créait le schéma. Un premier démarrage contre
  une base Azure vierge aurait échoué en `Schema validation: missing table [books]`. Ce
  n'était pas un raffinement mais un bloqueur

### ⚠️ Trois artefacts, et il n'existe pas de `spring-boot-starter-flyway`
| Artefact | Rôle | Symptôme s'il manque |
|----------|------|----------------------|
| `org.springframework.boot:spring-boot-flyway` | l'auto-configuration | **aucun** message : Flyway n'est jamais lancé |
| `org.flywaydb:flyway-core` | le moteur | absence de classe |
| `org.flywaydb:flyway-database-postgresql` | le dialecte | `Unsupported Database: PostgreSQL` |

→ ⚠️ **le premier est le piège**, et il a été rencontré pour de bon le 2026-09-17 : Boot 4 a
   sorti les auto-configurations de `spring-boot-autoconfigure` vers un module par
   technologie. Avec `flyway-core` seul, Flyway est bien dans le classpath et Boot ne
   l'exécute jamais, **en silence**
→ le symptôme accuse quelqu'un d'autre : `Schema validation: missing table [books]`, qui
   désigne Hibernate. Contre-épreuve faite : un balayage du classpath complet ne trouvait
   aucune classe `FlywayAutoConfiguration` ; après ajout de `spring-boot-flyway`, elle
   apparaît en `org/springframework/boot/flyway/autoconfigure/`
→ ⚠️ toute la documentation Flyway + Boot en circulation est écrite pour Boot 3, où
   `flyway-core` suffisait

### `baseline-on-migrate`, et pourquoi il n'est pas en prod
- `dev` et `docker` : **`baseline-on-migrate: true`**. Ces bases existent depuis avant
  Flyway — elles portent `books` mais aucune table `flyway_schema_history`, et Flyway refuse
  par défaut de démarrer sur un schéma non vide qu'il n'a pas créé. La clé lui fait poser une
  baseline en version 1, donc V1 n'est **pas** rejouée par-dessus une table déjà là
- `prod` : **volontairement absent**. Un schéma non vide sans historique y est une anomalie
  et doit faire échouer le démarrage. Baseliner une base inconnue reviendrait à déclarer
  conforme un schéma que personne n'a vérifié
- ⚠️ conséquence : les deux chemins produisent des historiques **différents**, et les deux
  sont vérifiés. Base vierge → une ligne `1 | create books table | SQL`. Base existante →
  une ligne `1 | << Flyway Baseline >> | BASELINE`. Constaté sur le compose le 2026-09-17

### La migration V1
- DDL **extrait de la base réelle** (`pg_dump --schema-only` sur le conteneur du compose) et
  non écrit de mémoire : une migration initiale divergente casserait toutes les bases en place
- deux écarts volontaires, aucun structurel : la contrainte d'unicité est nommée
  `uk_books_isbn` au lieu du hash `ukkibbepcitr0a3cpk3rfr7nihn` d'Hibernate (c'est ce nom qui
  apparaîtra dans l'erreur 23505), et l'ordre des colonnes suit l'entité
- ⚠️ les trois colonnes sont `NOT NULL` alors qu'aucun `@Column(nullable = false)` n'existe
  dans le code : **Hibernate applique les `@NotBlank` de Bean Validation au DDL**. Le filet
  « dupliqué » signalé dans « Couche API » a donc une conséquence sur le schéma
- ⚠️ **`validate` ne vérifie pas les contraintes d'unicité**, seulement tables, colonnes et
  types. `uk_books_isbn` pouvait donc disparaître de la migration sans qu'aucun démarrage
  n'échoue — d'où le test qui interroge `pg_constraint` directement

## Travail restant (dans l'ordre)
1. ✅ **Restreindre redirect URIs** (2026-08-24) — plus de `*` sur aucun client
2. ✅ **authorization_code + PKCE — joué de bout en bout le 2026-08-25**. Le bouton
   *Authorize* de Swagger UI redirige vers Keycloak, la connexion en `andriy` aboutit, et
   le retour porte un token utilisable sur `/api/books`. C'est la **première fois** que ce
   flow est prouvé dans le projet : jusque-là il n'était que *configuré*, et le mot de passe
   introuvable empêchait de le vérifier
   → ⚠️ `KeycloakRealmRolesIT` reste délibérément sur le **password grant** : ce test vérifie
      le *contenu* du token, pas la façon de l'obtenir, et PKCE n'est pas scriptable sans
      navigateur. Ne pas « finir le travail » en le migrant
   → ✅ **la collection Postman a suivi le 2026-08-25** : elle utilise le client public
      `postman` en `authorization_code + PKCE`. Le password grant ne subsiste plus que
      dans `KeycloakRealmRolesIT`, délibérément
3. ✅ **Config Docker faite (2026-08-27)** — `application-docker.yml` + `docker-compose.yml`,
   noms de service à la place de localhost. Le véhicule prévu le 2026-08-25 était le bon : un
   profil de plus, aucune modification d'`application.yml` ni de `dev`
   → ⚠️ **la crainte notée ici était infondée, et c'est vérifié** : `api/openapi.json` n'a
      **pas** eu à être régénéré. `OpenApiContractIT` épingle lui-même
      `app.openapi.oidc-issuer-uri` à `http://localhost:8081/…` par `@DynamicPropertySource`,
      précisément pour que le spec ne dépende pas de l'environnement. Contre-épreuve faite le
      2026-08-27 : le spec servi par l'application **conteneurisée** est identique au fichier
      commité
   → raison de fond : cette URL s'adresse au **navigateur**, qui joint Keycloak par l'hôte
      quoi qu'il arrive. `localhost:8081` y reste juste même quand l'application, elle, passe
      par le réseau interne
4. ✅ Test d'intégration sur la contrainte d'unicité ISBN (`BookIsbnUniquenessIT`)
5. ✅ Test d'intégration RBAC avec un JWT réellement signé (`BookRbacIT`)
   → ✅ complété par `KeycloakRealmRolesIT` (étape 3) : le realm émet bien le rôle dans
      `realm_access.roles`, composite ADMIN → USER inclus
6. ✅ **`MainController.profile` corrigé** (2026-08-24) — `ProfileResponse` (record) remplace
   le `Map.of`, qui refusait `null` et transformait un token valide sans `email` ni `scope`
   en **500**. Repéré en écrivant `BookRbacIT`
   → ⚠️ La cause profonde n'était pas un test qui aurait raté le cas : `MainController`
      n'était couvert par **aucun** test, ni unitaire ni IT. C'était le seul contrôleur du
      projet dans ce cas. D'où `MainControllerTest` (5 tests)
   → contre-épreuve faite : le test « token sans email ni scope » relancé contre l'ancien
      `Map.of` échoue bien en `NullPointerException`, et lui seul
7. ✅ **Compte admin Keycloak durci (2026-08-25)** — mot de passe aléatoire de 24 caractères
   au lieu d'`admin/admin`, dans `keycloak/dev-credentials.txt`
8. ✅ **Workflow GitHub Actions build + test** (2026-08-22) — `mvn verify` sur
   `ubuntu-latest`, vert au premier run. Confirme que la suite passe sur un clone neuf,
   ce qui n'était jusque-là qu'une hypothèse. Détail en Phase 2

## Conventions de code
- Java 21, Spring Boot 4, Maven
- Tests : JUnit 5 + Mockito, coverage minimum 80%
- Logs : SLF4J uniquement, jamais System.out
- Commits : conventional commits (feat:, fix:, refactor:, docs:)
- Pas de secrets dans le code ou fichiers versionnés
- Git (depuis le 2026-08-21) : `feat/*` ou `fix/*` → merge dans **`develop`** → push →
  CI verte → `merge --no-ff` dans `master`. Toujours pas de PR sur ce projet solo
  → ⚠️ `develop` existe pour que la CI tourne **avant** que master soit touché. Sans PR,
     il n'y a aucun autre point d'interception entre le merge et master : une CI déclenchée
     sur le seul push de master n'annoncerait la casse qu'une fois master déjà cassé,
     en local *et* sur origin
  → ⚠️ rien ne l'impose **mécaniquement** : les branch protections GitHub s'appuient sur
     les checks d'une PR. C'est donc de la discipline, pas une barrière. Le jour où une
     vraie barrière est voulue, c'est le moment où les PR deviennent utiles

## Tests & outillage
- 42 tests unitaires (Surefire) + 27 tests d'intégration (Failsafe, `*IT`), couverture
  instructions **98,4 %** (mesuré le 2026-08-24, `mvn verify`, build complet ~1 min 46)
  → le bond 90,8 % → 98,4 % vient presque entièrement de `MainControllerTest` : ce
     contrôleur n'était couvert par rien du tout
- ⚠️ **`mvn verify` exige Docker** depuis les tests d'intégration : il démarre Postgres **et**
  Keycloak. `mvn test` reste utilisable sans Docker : les `*IT` sont sous Failsafe, pas Surefire
- Tests d'intégration (chantier `docs/plan-testcontainers.md`) :
  - `BookIsbnUniquenessIT` — chaîne réelle Postgres 23505 → Hibernate → Spring Data
  - `BookRbacIT` — chaîne réelle JWT signé → validation signature/`iss`/`exp` →
    `KeycloakRealmRoleConverter` → `AuthorizationFilter` → règles `SecurityConfig`.
    Depuis le passage à Cucumber, ne garde que les cas sans formulation métier (401/403)
    → ⚠️ **plus deux verts délibérés** (`GET /api/books` en USER, `/api/hello` sans rôle).
       Ne pas les migrer « pour finir le travail » : sans eux la classe ne contiendrait que
       des échecs attendus, et un JWKS jamais joint la laisserait verte, tous les cas
       tombant en 401 pour la mauvaise raison
  - `KeycloakRealmRolesIT` — le seul test à démarrer un vrai Keycloak. Vérifie que le realm
    **émet** bien les rôles dans `realm_access.roles` (et le composite ADMIN → USER), ce que
    les JWT forgés de `BookRbacIT` ne peuvent pas prouver : ils testent le code contre *notre
    idée* de ce que Keycloak produit
  - `FlywaySchemaIT` — sur une base **vierge**, prouve que le schéma est monté par
    `db/migration` et qu'il concorde avec les entités. C'est la situation d'un premier
    déploiement, la seule qu'aucun test ne couvrait : la base de dev portait un schéma créé
    par `ddl-auto: update` des mois plus tôt, donc rien ne distinguait « le schéma est
    correct » de « le schéma était déjà là »
    → ⚠️ **un vert de contrôle** y assert que `ddl-auto` vaut bien `validate`. Sans lui, la
       classe resterait verte si Hibernate recréait le schéma lui-même, et la concordance
       entités ↔ tables deviendrait tautologique. Même logique que les deux verts délibérés
       de `BookRbacIT`
  - `BookRbacCucumberIT` — la matrice RBAC en Gherkin (`src/test/resources/features/`),
    6 scénarios issus d'une seule table d'exemples. La table RBAC ci-dessus cesse d'être une
    documentation qu'on espère à jour : ajouter une règle, c'est ajouter une ligne

## Cucumber (2026-08-22)
- Glue dans `src/test/java/.../cucumber/` : `BookRbacCucumberIT` (suite JUnit Platform),
  `CucumberSpringConfiguration` (le contexte, repéré par `@CucumberContextConfiguration`),
  `BookRbacStepDefinitions` (les pas)
- ⚠️ **`@Testcontainers` / `@Container` ne fonctionnent PAS sous le moteur Cucumber** : ce
  sont des extensions JUnit **Jupiter**, que ce moteur n'exécute pas. Annoté, un conteneur
  ne démarre jamais → `static { POSTGRES.start(); }`
  → la ligne de partage à retenir : **TestContext Framework oui, extensions Jupiter non**.
     `@ServiceConnection` et `@DynamicPropertySource` marchent, `cucumber-spring` passant
     par le TestContext comme n'importe quel test Spring
  → troisième manifestation du même genre de piège, après l'isolation Mockito et l'ordre
     des callbacks en lifecycle PER_CLASS
- **Gherkin en français, annotations `@Given`/`@When`/`@Then` en anglais** : les deux langues
  sont indépendantes, Cucumber ne regarde que l'expression de l'annotation
- ⚠️ `@SelectPackages("features")` et non `@SelectClasspathResource` : un répertoire du
  classpath est un « package » pour JUnit, sinon Cucumber avertit à chaque exécution
- ⚠️ Le suffixe `IT` de la suite n'est pas décoratif : il la place hors des includes de
  Surefire (`*Test`). Sans lui, `mvn test` démarrerait un conteneur Postgres et cesserait
  d'être utilisable sans Docker — invariant vérifié le 2026-08-22
- ⚠️ La table d'exemples ne contient jamais `ADMIN` seul, toujours `USER,ADMIN` : c'est le
  composite Keycloak rendu visible. Une ligne `ADMIN` seule décrirait un token inexistant
- ⚠️ Ne pas juger cette étape au delta de couverture (90,8 % avant comme après) : elle ne
  couvre aucune ligne neuve. Ce qu'elle change est la lisibilité de règles déjà testées
- ⚠️ Ne pas juger `KeycloakRealmRolesIT` au delta de couverture : il n'en apporte **aucun**
  (90,8 % avant comme après), car il retraverse des lignes déjà couvertes. Le risque qu'il
  couvre — la conformité realm ↔ converter — n'est pas mesurable par JaCoCo
- Realm de test : `src/test/resources/keycloak/demo-bank-test-realm.json`, **versionné** et
  sans secret (client `publicClient: true` → le password grant ne réclame pas de client_secret)
  → à ne pas confondre avec `keycloak/demo-bank-realm.json`, l'export du realm de dev, gitignoré
  → ⚠️ aucun commentaire possible dans ce JSON : l'import Keycloak rejette tout champ inconnu
- ⚠️ **Testcontainers 2.x n'a pas de module Keycloak utilisable** (le module communautaire est
  écrit contre l'API 1.x) → `GenericContainer` + `--import-realm`, aucune dépendance ajoutée
- Support de test réutilisable dans `src/test/java/.../support/` :
  - `JwtForger` — forge des JWT réellement signés en RS256 avec les claims Keycloak
  - `LocalJwksServer` — faux endpoint OIDC (découverte + JWKS) sur port aléatoire
  → ⚠️ `BookRbacIT` détient **deux** clés RSA : une publiée dans le JWKS, une jamais publiée.
     La seconde forge un token aux claims valides mais signé par une clé inconnue — sans ce
     cas, rien ne prouve que la signature est vérifiée plutôt que le contenu cru sur parole
- ⚠️ Pour ne jouer qu'un seul test d'intégration, **ne pas** utiliser `-Dtest=` : cela écrase
  les includes de Surefire, qui ramasse alors la classe `*IT` et court-circuite Failsafe.
  Utiliser `-Dit.test=<Classe> -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false`
- ⚠️ `mvn test` ne génère **pas** le rapport JaCoCo : le goal `report` est bindé sur
  la phase `verify`. Utiliser `mvn verify` (ou `mvn clean install`)
  → rapport HTML dans `target/site/jacoco/index.html`
- `BookMapperTest` instancie directement `new BookMapperImpl()` : le mapping est une
  logique pure, le mocker ne testerait rien
- `BookControllerTest` mocke `BookMapper` pour isoler le contrôleur
- ⚠️ `jwt().authorities(...)` **remplace** les authorities par défaut du post-processor
  (`SCOPE_read`), il ne les complète pas → on fournit directement le résultat attendu
  du converter, ce qui découple le test du contrôleur de celui du mapping des rôles
- `KeycloakRealmRoleConverterTest` instancie le converter directement : classe sans
  dépendance ni état, aucun contexte Spring nécessaire
- ✅ `mvn verify` tourne **sans** `DB_USERNAME` / `DB_PASSWORD` (vérifié le 2026-08-18) :
  aucun test ne charge la datasource (`@WebMvcTest` + tests unitaires purs).
  Ces variables ne sont nécessaires que pour `mvn spring-boot:run`
- ⚠️ **Aucun test n'utilise `@ActiveProfiles`** : le profil `dev` (actif par défaut depuis le
  2026-08-25) s'applique donc aussi sous test, et chaque `*IT` surcharge ce qui le concerne
  par `@DynamicPropertySource` (issuer-uri) ou `@ServiceConnection` (datasource). C'est ce qui
  a permis au découpage de ne rien casser
  → ⚠️ poser un `@ActiveProfiles("prod")` ferait échouer le démarrage du contexte, et c'est
     voulu : le profil prod n'a **aucune** valeur par défaut
- ⚠️ Le projet fixe `junit.jupiter.testinstance.lifecycle.default=per_class`, avec **deux**
  conséquences fâcheuses :
  1. l'isolation des mocks Mockito est cassée → forcer `@TestInstance(PER_METHOD)` sur les
     classes de test qui utilisent des mocks
  2. JUnit instancie la classe **avant** les callbacks `beforeAll`, donc `SpringExtension`
     charge le contexte (et résout `@DynamicPropertySource`) avant que `@Container` n'ait
     démarré le conteneur → `Mapped port can only be obtained after the container is started`.
     Un conteneur dont un `@DynamicPropertySource` lit le port mappé doit donc être démarré
     dans un **bloc statique** (cf. `KeycloakRealmRolesIT`). `@ServiceConnection` échappe au
     piège : son démarrage est délégué au cycle de vie de Spring Boot, pas à l'extension JUnit

## OpenAPI / Swagger UI (2026-08-24)
- springdoc **3.1.0** — ⚠️ **jamais une 3.0.x** : elles dépendent de Jackson 2 alors que
  Boot 4 est passé à Jackson 3 (le projet importe bien `tools.jackson.databind.ObjectMapper`),
  d'où un `ClassNotFoundException: com.fasterxml.jackson.databind.node.ObjectNode` au
  démarrage. La 3.1.0 est alignée sur Boot 4.1.0, exactement le parent du pom
  → curiosité vérifiée : la 3.1.0 embarque **son propre** Jackson 2 via `swagger-core-jakarta`.
     Les deux générations coexistent donc dans le classpath, et c'est voulu
- **Code-first**, pas contract-first : les records Java font foi, springdoc en dérive le spec.
  Écrire un `openapi.yaml` à la main recréerait la double source de vérité que la décision 4
  de `docs/plan-testcontainers.md` a refusée pour le schéma de base
- `api/openapi.json` est **versionné**, et c'est le cœur du dispositif : l'UI Angular vivra
  dans un **dépôt séparé**, ce fichier est donc ce qui traverse la frontière entre les deux
  repos pour générer le client TypeScript
  → `OpenApiContractIT` compare le spec produit au fichier commité et **échoue s'ils
     divergent** (régénérer avec `mvn verify -Dopenapi.regenerate=true`). Sans ce garde-fou,
     le contrat redeviendrait « une documentation qu'on espère à jour » — exactement le
     reproche que l'étape Cucumber adressait à la table RBAC
  → ⚠️ pourquoi un IT et pas `springdoc-openapi-maven-plugin` : ce plugin démarre
     l'application réelle, qui exige Postgres sur 5433 **et** un Keycloak sur 8081. Aucun des
     deux n'existe sur un runner GitHub Actions
- ⚠️ **Deux valeurs sont figées en dur dans le spec, pour deux raisons opposées** :
  · `servers` = `http://localhost:8080` — **par défaut** depuis le 2026-12-14
    (`app.openapi.server-url`, surchargée pour la démo AWS) — sinon springdoc la dérive de la requête entrante
    (`http://localhost` sous MockMvc, `http://localhost:8080` sur l'app réelle) et
    `OpenApiContractIT` échouerait au hasard. Vérifié : le spec servi par l'application
    réelle est **identique** au fichier commité
  · l'URL de découverte OIDC est au contraire **dérivée** de `app.openapi.oidc-issuer-uri`,
    qui se réfère à l'`issuer-uri` du resource server. La coder en dur créerait une seconde
    source de vérité pour une URL que la dockerisation va changer
- ⚠️ `@Configuration` sur `OpenApiConfig` n'est **pas** décoratif : springdoc récupère la
  définition via `getBeansWithAnnotation`. Sur une classe qui n'est pas un bean, elle serait
  ignorée sans le moindre avertissement
- ⚠️ **Schéma de sécurité en `OAUTH2`, et non `OPENIDCONNECT`** (2026-12-10). En
  `OPENIDCONNECT`, Swagger UI affichait **tous** les flows annoncés par la découverte de
  Keycloak — une dizaine, dont `password` et `client_credentials`, que le client `swagger-ui`
  refuse. `OAUTH2` n'en déclare qu'un, `authorizationCode`. Le prix : les URL `/auth` et
  `/token` suivent la convention de chemins de Keycloak, mais restent **dérivées** de
  `app.openapi.oidc-issuer-uri`
- ✅ **Réponses réelles documentées** (2026-12-10). Sans annotation, springdoc annonçait 200
  partout — y compris pour `POST` (en réalité **201**) et `DELETE` (**204**). Le client TS
  généré aurait hérité de ces codes faux. Désormais : `@ApiResponse` par opération, 400 / 404 /
  409 en `application/problem+json` avec le schéma `ProblemDetail`
  → ⚠️ **401 et 403 sont documentés SANS corps**, par des réponses réutilisables
     (`components.responses.Unauthorized` / `Forbidden`, déclarées dans `OpenApiConfig`) : ils
     viennent de Spring Security, pas de `GlobalExceptionHandler`, et partent vides avec le
     seul en-tête `WWW-Authenticate`. Les décrire en `ProblemDetail` serait faux
  → 401/403 au niveau de la **classe** `BookController` (toute route exige au moins USER) ;
     `/api/profile` et `/api/hello` n'ont que 401 (authentifié, aucun rôle requis)
- `/public/ping` porte `@SecurityRequirements` (vide) pour **retirer** l'exigence globale :
  le spec le présente donc en `security: []`, cohérent avec son `permitAll`
- ⚠️ `/swagger-ui/**` et `/v3/api-docs/**` sont en `permitAll` dans `SecurityConfig`. Sans
  cela, `.anyRequest().authenticated()` renverrait 401 sur la page elle-même, donc
  impossible d'atteindre le bouton *Authorize* qui sert justement à obtenir un token.
  Poule et œuf → **le spec est donc public, à restreindre avant toute exposition**

## Profils Spring & lancement (2026-08-25, `docker` ajouté le 2026-08-27)
- Quatre fichiers dans `src/main/resources/` :

  | Fichier | Contenu |
  |---------|---------|
  | `application.yml`       | le commun : port, nom, springdoc, `app.openapi`, `logging.root` |
  | `application-dev.yml`   | localhost:8081 / localhost:5433, `ddl-auto: validate`, `baseline-on-migrate`, `show-sql`, TRACE security |
  | `application-docker.yml`| noms de service `keycloak` / `postgres`, `issuer-uri` **et** `jwk-set-uri` dissociés |
  | `application-prod.yml`  | tout depuis l'environnement, `ddl-auto: validate`, springdoc coupé |

- ⚠️ **`spring.profiles.active: dev` est le défaut**, posé dans `application.yml` : la prod
  doit être demandée explicitement (`--spring.profiles.active=prod` ou `SPRING_PROFILES_ACTIVE`),
  jamais obtenue par accident. C'est aussi ce qui laisse la suite de tests inchangée
- ⚠️ **`app.openapi.oidc-issuer-uri` reste dans le commun**, et non dans chaque profil : c'est
  la *référence* qui est commune, pas la valeur. Elle suit donc l'issuer-uri du profil actif,
  et `OpenApiContractIT` continue de la figer de son côté
- ⚠️ Le profil prod n'a **aucune valeur par défaut** (`${DB_URL}`, `${KEYCLOAK_ISSUER_URI}`) :
  un démarrage sans ces variables doit échouer bruyamment plutôt que se rabattre en silence
  sur une base de développement
- `.env` à la racine (gitignoré) porte les variables. Il n'y a **pas** de modèle versionné :
  un `.env.example` a existé le 2026-08-25 puis a été supprimé, ne portant aucune information
  que ces deux lignes ne donnent pas
  ```
  DB_USERNAME=demo
  DB_PASSWORD=<le mot de passe du conteneur postgres-local>
  ```
  → ⚠️ `.env` n'est lu que par le **lancement VS Code** (clé `envFile`). Un
     `mvn spring-boot:run` dans un terminal prend les variables du shell, pas ce fichier
  → le profil `prod` en attend deux autres, `DB_URL` et `KEYCLOAK_ISSUER_URI`
- `.vscode/launch.json` est **versionné** depuis le 2026-08-25 : deux configurations,
  `springsecurity [dev]` et `springsecurity [prod]`, listées dans le déroulant du panneau
  *Run and Debug*. C'est l'équivalent des Run Configurations d'IntelliJ
  → ⚠️ la règle du `.gitignore` est `.vscode/*` et **non** `.vscode/` : git ne descend pas
     dans un répertoire exclu, donc un `!.vscode/launch.json` y serait resté sans effet.
     `.vscode/settings.json` reste ignoré (réglages de confort personnels)
- ⚠️ Le profil ne dit **rien** de l'endroit où tournent Postgres et Keycloak : `dev` suppose
  toujours les conteneurs locaux sur 5433 et 8081. La dockerisation ajoutera un profil, elle
  ne modifiera pas `dev`

## Docker & compose (2026-08-27)
- `docker compose up -d --build` monte **PostgreSQL + Keycloak + l'application**. Depuis un
  clone neuf, sans rien créer : validé le 2026-08-27 dans un répertoire temporaire
- ⚠️ **EXCLUSIF avec les conteneurs de dev du poste** : Keycloak doit occuper 8081 ici aussi,
  puisque c'est l'URL que les tokens porteront. `docker stop keycloak` avant. PostgreSQL ne
  publie **aucun** port dans le compose, donc aucun conflit avec `postgres-local` sur 5433

### Le piège de l'`iss`, et sa solution
⚠️ **C'est le seul point réellement difficile de la dockerisation.** L'issuer a deux
consommateurs qui ne sont pas au même endroit du réseau :

| Qui | Joint Keycloak par |
|-----|--------------------|
| Le navigateur (Swagger UI, Postman) | `http://localhost:8081/…` — port publié sur l'hôte |
| Spring, depuis son conteneur | `http://keycloak:8080/…` — nom de service |

Keycloak dérivant le claim `iss` de l'URL appelée, un token pris par le navigateur porte
`localhost:8081` alors que Spring attendrait `keycloak:8080` → **401 sur tout**, avec une
configuration qui paraît correcte fichier par fichier.

Solution, **par la configuration seule, sans une ligne de Java** :
```yaml
issuer-uri:  http://localhost:8081/realms/demo-bank                              # ce qu'on EXIGE
jwk-set-uri: http://keycloak:8080/realms/demo-bank/protocol/openid-connect/certs # d'où on LIT
```
→ quand `jwk-set-uri` est présent, Boot ne fait **aucune découverte OIDC** et applique quand
   même le validateur d'issuer bâti depuis `issuer-uri`. Les deux rôles que l'`issuer-uri`
   cumule en profil `dev` se séparent
→ côté Keycloak, `KC_HOSTNAME: http://localhost:8081` **fige** le claim `iss`
→ ⚠️ **effet de bord** : le décodeur se construit sans appel réseau, donc l'application ne
   meurt **plus** au démarrage si Keycloak est absent (contrairement aux profils `dev` et
   `prod`) — elle échoue au premier token. Le `condition: service_healthy` reste dans le
   compose : mieux vaut un démarrage ordonné qu'un 401 inexpliqué

### Le realm du compose
- `docker/keycloak/demo-bank-realm.json` — **versionné et sans aucun secret**
- ⚠️ **Deux clients seulement** (`swagger-ui`, `postman`), là où le realm de dev en a trois :
  `spring-api-client` est **délibérément absent**. Un resource server ne s'authentifie jamais
  comme client, et le password grant — son unique consommateur — a quitté le projet le
  2026-08-25. Le realm est donc sans secret **par construction**
  → ⚠️ divergence assumée : `docs/token-keycloak.html` décrit le realm à trois clients. C'est
     vrai de `keycloak/demo-bank-realm.json` (dev), faux de celui du compose
- ⚠️ **Aucun volume sur Keycloak** : le realm est réimporté à chaque démarrage. C'est ce qui
  désamorce le piège `IGNORE_EXISTING` — avec un volume, modifier le realm versionné n'aurait
  aucun effet, sans le moindre message

### L'image
- `Dockerfile` multi-stage JDK → JRE. **164 Mo** (`docker image inspect`)
- ⚠️ **`docker image ls` affiche 575 Mo et ment** : BuildKit produit des manifestes
  d'attestation et `ls` additionne tout. Se fier à `inspect`
- Jar éclaté en 4 couches : **63,2 Mo de dépendances contre 221 Ko d'application**. Un commit
  n'invalide que la dernière
- ⚠️ **`-Djarmode=tools` et non `-Djarmode=layertools`** : ce dernier a disparu après Boot 3.2
  et reste partout dans la documentation en circulation
- ⚠️ L'ENTRYPOINT n'est **pas** `java -jar` : l'extraction produit un jar **éclaté**. C'est
  `org.springframework.boot.loader.launch.JarLauncher` — le segment `.launch` date de Boot 3.2
- ⚠️ `.dockerignore` en **liste blanche** (`*` puis réintroduction). Une liste noire ne
  protège que ce qu'on a pensé à nommer ; ici le contexte de build côtoie `.env`,
  `dev-credentials.txt` et le realm de dev. Une couche d'image reste lisible même si une
  instruction ultérieure supprime le fichier
- ⚠️ **`mvnw` était enregistré en mode 100644**, sans bit exécutable — corrigé le 2026-08-27.
  `./mvnw` échouait en `exit 126` sur tout clone Linux, et rien ne l'avait détecté : la CI
  appelle `mvn` et non `./mvnw`
- Healthchecks : `eclipse-temurin:21-jre` **a** curl (base Ubuntu) → `/public/ping`. L'image
  Keycloak n'a ni curl ni wget ni nc, mais elle a bash → redirection `/dev/tcp` sur
  `/health/ready` (port 9000, `KC_HEALTH_ENABLED`)
- Mot de passe d'admin : **arbitré par le binding réseau, pas par sa valeur**. Les ports sont
  publiés sur `127.0.0.1` et non `0.0.0.0`, donc `admin` par défaut (surchargeable par
  `KC_ADMIN_PASSWORD`) est acceptable pour la même raison qu'`andriy/password`. Le durcissement
  du 2026-08-25 visait le conteneur de dev longue durée, lui exposé sur toutes les interfaces
- ⚠️ **Le bind-mount du realm est refusé depuis `/tmp`** (`mounts denied: … not shared from
  the host`) : c'est le partage de fichiers du démon, pas un défaut du compose. Cloner sous
  `$HOME`

## Reconstruire l'environnement de dev (2026-08-25)
⚠️ **Un clone neuf n'a que le code.** Tout ce qui porte un secret est gitignoré et ne suit
donc pas le dépôt : le realm Keycloak, ses identifiants, `.env`, l'environnement Postman.
C'est exactement ce qui a produit le faux « mot de passe changé » du 2026-08-24.

→ ✅ **depuis le 2026-08-27, cette procédure n'est plus la seule voie d'entrée** :
   `docker compose up` monte tout sans rien réclamer (section « Docker & compose »). Elle
   reste nécessaire pour le **mode de travail VS Code**, qui suppose les conteneurs du poste
   — pas pour voir le projet fonctionner. Ordre :

1. **PostgreSQL**
   ```bash
   docker run -d --name postgres-local \
     -e POSTGRES_DB=demo_db -e POSTGRES_USER=demo -e POSTGRES_PASSWORD=<mdp> \
     -p 5433:5432 -v postgres-local-data:/var/lib/postgresql/data \
     --restart unless-stopped postgres:17
   ```
2. **`.env` à la racine**, avec `DB_USERNAME=demo` et `DB_PASSWORD=<le même mdp>`
3. **Keycloak** — le realm est importé au démarrage, rien à faire à la main :
   ```bash
   docker run -d --name keycloak -p 8081:8080 \
     -e KC_BOOTSTRAP_ADMIN_USERNAME=admin -e KC_BOOTSTRAP_ADMIN_PASSWORD=<mdp> \
     -v "$PWD/keycloak:/opt/keycloak/data/import:ro" \
     --restart unless-stopped quay.io/keycloak/keycloak:26.6.4 start-dev --import-realm
   ```
   → si `keycloak/demo-bank-realm.json` manque aussi, le partir de
      `src/test/resources/keycloak/demo-bank-test-realm.json`, **versionné** celui-là :
      il a déjà les rôles, le composite et les deux utilisateurs. Y ajouter le client
      confidentiel `spring-api-client` et le client public `swagger-ui`
4. **Postman** : recréer l'environnement depuis `...example.json` avec le nouveau secret
5. **Identité git** : `git config user.email` — elle n'est pas dans le dépôt non plus

- ⚠️ Compter ~20 s avant que le realm réponde ; l'application, elle, démarre en ~7 s
- ⚠️ L'application **ne démarre pas** sans Keycloak joignable : le `NimbusJwtDecoder` va
  chercher `.well-known/openid-configuration` au démarrage du contexte. Une base absente
  se voit plus tard, un Keycloak absent tue le boot
- ✅ Chaîne complète vérifiée le 2026-08-25 contre l'application réelle :

  | Requête | Attendu | Obtenu |
  |---------|---------|--------|
  | `/api/profile` sans token | 401 | ✅ |
  | `/api/profile` (andriy) | 200 | ✅ |
  | `GET /api/books` (marie, USER) | 200 | ✅ |
  | `DELETE /api/books/1` (marie) | 403 | ✅ |
  | `DELETE /api/books/1` (andriy) | 404 | ✅ |

  → le couple **403 / 404** est la preuve la plus parlante : marie est arrêtée par
     `AuthorizationFilter`, andriy le franchit et atteint un contrôleur qui ne trouve rien
     dans une base vide

## Collections de requêtes
- `postman/Security.postman_collection.json` — versionné, **13 requêtes** (dossiers
  Public / Auth / Books), sans secrets
- ✅ **Migrée vers `authorization_code + PKCE` le 2026-08-25**, et **jouée avec succès dans
  Postman le même jour**. L'auth de collection est passée de `bearer {{access_token}}` à
  `oauth2` : Postman détient le token lui-même et toutes les requêtes en héritent
  → ⚠️ **cocher « Authorize using browser »** dans Postman : c'est cette case qui fait passer
     le flow par `https://oauth.pstmn.io/v1/callback`. Décochée, Postman utilise sa fenêtre
     intégrée avec une autre callback, que Keycloak rejette en 400 (`Invalid parameter:
     redirect_uri`) — le client `postman` ne déclare que celle-là
  → le jeton s'obtient par l'onglet **Authorization** de la collection, bouton
     *Get New Access Token*, qui ouvre Keycloak dans un navigateur
  → ⚠️ `client_authentication: none` est indispensable : sans lui Postman enverrait un
     `client_secret` vide, que Keycloak rejette sur un client public
- ⚠️ **La requête `Get Token` a été supprimée**, et il ne faut pas la réintroduire : un flow
  PKCE se joue dans un navigateur, il ne se scripte pas. C'est la même raison qui garde
  `KeycloakRealmRolesIT` sur le password grant
- ✅ **Plus aucun environnement Postman n'est nécessaire** : sans password grant, la
  collection ne réclame ni `clientSecret` ni `password`. `Local Dev.postman_environment.json`
  (gitignoré) et son modèle `...example.json`, vidé de ses valeurs, sont devenus vestigiaux
- `requests/*.http` — clients HTTP IntelliJ, **gitignorés** (secrets locaux)

## ⚠️ Points d'attention critiques
- ✅ **client_secret régénéré le 2026-08-25** : le `cKnf6Y0W...` n'est plus en service, le
  realm reconstruit porte un secret neuf (dans `keycloak/dev-credentials.txt`)
  → ✅ **historique réécrit le 2026-12-10** (`git filter-repo --replace-text`) : la valeur
     complète est remplacée par `***REMOVED***` dans tous les commits. Seul subsiste le
     préfixe de 8 caractères cité dans ce fichier, sans valeur
  → même passe : `--mailmap` a retiré l'adresse professionnelle d'un commit. Tous les
     identifiants de commit antérieurs au 2026-12-10 ont donc changé
  → ⚠️ **le dépôt GitHub a été supprimé puis recréé** sous le même nom, et non pas
     force-pushé : GitHub conserve les refs `refs/pull/*` d'une PR fusionnée, que le
     force-push ne peut pas toucher. La PR n° 1 aurait gardé l'ancien historique en ligne
  → ⚠️ **Postman est à remettre à jour** : `postman/Local Dev.postman_environment.json` est
     gitignoré donc absent d'un clone neuf, et l'ancien secret n'y fonctionnerait plus.
     Le recréer depuis `...example.json`
- password grant = local dev seulement. Depuis le 2026-08-25 il ne subsiste **que** dans
  `KeycloakRealmRolesIT`, et c'est délibéré. Les deux clients interactifs — `swagger-ui` et
  `postman` — sont en `authorization_code + PKCE`, flow vérifié dans un navigateur
- ⚠️ **Swagger UI et le spec OpenAPI sont accessibles sans authentification** en dev → reste
  vrai sur le profil `dev`, au même titre que les redirect URIs
  → ✅ **traité pour la prod (2026-08-25)** : `application-prod.yml` pose
     `springdoc.api-docs.enabled: false` + `swagger-ui.enabled: false`, les deux routes
     répondent alors 404
  → ⚠️ **coupé, et non protégé** : le `permitAll` de `SecurityConfig` reste indispensable
     (sans lui la page part en 401, donc le bouton *Authorize* qui sert à obtenir le token
     est inatteignable — poule et œuf). La seule fermeture propre est la suppression
- ✅ **localhost:8081 dans issuer-uri — résolu le 2026-08-27**, mais pas comme annoncé ici.
  Ni `host.docker.internal`, ni un simple remplacement par le nom de service : le claim `iss`
  d'un token doit rester l'URL vue par le **navigateur**, alors que Spring lit les clés depuis
  le réseau interne. Ces deux URL ne peuvent pas être la même valeur
  → la solution est de **dissocier les deux rôles** que l'`issuer-uri` cumule : `issuer-uri`
     pour l'émetteur exigé, `jwk-set-uri` pour l'adresse où lire les clés. Voir « Docker &
     compose »
  → `localhost:5433` (datasource) était en revanche bien un simple remplacement :
     `postgres:5432`, le port du conteneur et non celui publié sur l'hôte
- JAVA_HOME système (User + Machine) = jdk-21.0.11 → correct, rien à faire
  → mais un processus lancé avant ce réglage peut hériter d'un ancien jdk-17 :
     `mvn compile` passe et `mvn spring-boot:run` échoue en
     UnsupportedClassVersionError (class file version 65.0 vs 61.0)
  → dans ce cas, redémarrer le terminal, ou exporter
     JAVA_HOME="C:/Program Files/Java/jdk-21.0.11" pour la session

## Commandes custom disponibles
- /security-review → review sécurité OAuth2/Keycloak/Spring

## Plan de développement

### Phase 1 — Spring Security + Keycloak (TERMINÉE)
- [x] Keycloak Docker local fonctionnel
- [x] Spring Boot Resource Server JWT
- [x] PostgreSQL Docker + Spring Data JPA connectés
- [x] CRUD /api/books (entité, repository, service, contrôleur, tests)
- [x] Couche DTO + MapStruct (l'entité JPA n'est plus exposée par l'API)
- [x] Gestion d'erreurs : 400 validation · 404 introuvable · 409 ISBN dupliqué
- [x] Identifiants DB externalisés en variables d'environnement
- [x] Collection Postman alignée sur l'API, secrets hors du versionné
- [x] Rôles realm USER/ADMIN dans Keycloak (ADMIN composite → inclut USER)
- [x] JwtAuthenticationConverter : realm_access.roles → authorities ROLE_*
- [x] RBAC sur /api/books (lecture+création USER · modification+suppression ADMIN)
- [x] Tests d'intégration Testcontainers (Postgres, JWT forgés, vrai Keycloak) + Cucumber
- [x] Erreurs unifiées en ProblemDetail (RFC 7807)
- [x] Contrat OpenAPI versionné + test anti-dérive (`api/openapi.json`)
- [x] Swagger UI en client public authorization_code + PKCE — flow joué dans un navigateur
      le 2026-08-25, jusqu'au token utilisable sur `/api/books`
- [x] Profils Spring dev/prod + configurations de lancement VS Code versionnées
- [x] Migrer la collection Postman vers authorization_code + PKCE — client dédié `postman`,
      requête `Get Token` supprimée, environnement devenu inutile

### Phase 2 — CI, Docker, AWS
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

### Phase 2 bis — UI Angular (dépôt séparé)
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

### Phase 3 — IA Générative + RAG
⚠️ **Décision (2026-09-14) : `pgvector` sur PostgreSQL plutôt qu'Azure AI Search.** Coût :
Azure AI Search facture même au repos, PostgreSQL est déjà en place dans le projet (base
`demo_db`) et l'extension `pgvector` ajoute le stockage vectoriel sans nouveau service Azure.

- [ ] Intégrer **Amazon Bedrock** (remplace Azure OpenAI depuis la décision AWS du 2026-12-14)
- [ ] Activer `pgvector` sur le PostgreSQL existant, RAG dessus (remplace Azure AI Search)
- [ ] Endpoints IA dans le projet

### Phase 4 — Observabilité
- [ ] OpenTelemetry
- [ ] Traces + métriques sur **CloudWatch** (remplace Azure Monitor ; OpenTelemetry, lui, ne
      change pas : c'est précisément son intérêt)