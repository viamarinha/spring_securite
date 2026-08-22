# Projet : springsecurity

## Objectif
Devenir développeur backend moderne — projet démontrable couvrant :
Java 21 · Spring Boot 4 · Azure · IA générative (Azure OpenAI)
RAG avec Azure AI Search · Docker · GitHub Actions
OAuth2/OIDC (Keycloak) · OpenTelemetry · Déploiement Cloud

## Phase actuelle : Phase 1 — Spring Security + Keycloak local

## Chantier en cours
✅ **Terminé le 2026-08-22.** Les 4 étapes du chantier Testcontainers sont faites, et la CI
GitHub Actions tourne. `docs/plan-testcontainers.md` est **conservé** malgré sa mention
« jetable » d'origine : ses décisions durables sont remontées ici, mais lui seul garde le
rationnel des options écartées et les deux affirmations que le chantier a démenties en
cours de route. En cas de divergence entre les deux fichiers, **CLAUDE.md fait foi**.

Prochain sujet non tranché : point 6 du travail restant (`MainController.profile` et son
`Map.of` sur des claims potentiellement absents).

## Stack technique
- Java 21, Spring Boot 4, Maven
- Keycloak local Docker → http://localhost:8081
- Realm applicatif : demo-bank (≠ realm master)
- Client OIDC : spring-api-client (confidentiel, client_secret requis)
- Spring Boot en Resource Server JWT (port 8080)
- PostgreSQL 17 via Docker → localhost:5433 (base demo_db)
- Spring Data JPA + HikariCP
- MapStruct 1.6.3 pour le mapping entité ↔ DTO (processeur d'annotations)
- Lombok (⚠️ ordre imposé dans annotationProcessorPaths :
  lombok → lombok-mapstruct-binding → mapstruct-processor)

## État Keycloak
- ✅ Keycloak tourne via Docker sur port 8081
- ✅ Realm demo-bank créé et fonctionnel
- ✅ Endpoint OIDC vérifié : http://localhost:8081/realms/demo-bank/.well-known/openid-configuration
- ✅ Client spring-api-client configuré (Standard flow + Direct access grants)
- ✅ Utilisateur test : andriy / andriy@test.com / password fonctionnel
- ✅ Password grant vérifié (HTTP 200, access_token + refresh_token OK)
- ⚠️ Compte admin Keycloak encore temporaire → à durcir
- ⚠️ redirect URIs = * → à restreindre avant prod
- ✅ Rôles realm USER et ADMIN créés (2026-08-18)
  → **ADMIN est un rôle composite qui inclut USER** : un administrateur porte donc
     les deux rôles dans `realm_access.roles`, et passe les règles `hasRole("USER")`
- ✅ Utilisateurs de test : andriy → ADMIN (donc USER aussi) · marie → USER seul
  → marie sert précisément à vérifier les 403 sur PUT/DELETE
- ✅ Exports du realm dans `keycloak/` (demo-bank-realm.json, demo-bank-users.json)
  → **gitignorés** : l'export du realm contient le client_secret de spring-api-client
     en clair. À réimporter manuellement après un `docker rm` du conteneur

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
- ✅ `KeycloakRealmRoleConverter` + `JwtAuthenticationConverter` (2026-08-18)
  → mappe `realm_access.roles` en authorities `ROLE_*`, **sans perdre** les `SCOPE_*`
     produits par le `JwtGrantedAuthoritiesConverter` par défaut
- ✅ RBAC actif sur /api/books (voir la section dédiée ci-dessous)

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
- ✅ Entité `Book` (books) + `BookRepository extends JpaRepository<Book, Long>`
- ✅ `ddl-auto: update` → le schéma est généré par Hibernate (pas de migration Flyway/Liquibase)
- ⚠️ `Book.isbn` porte `@Column(unique = true)` : un doublon remonte en
  PSQLException 23505 → Hibernate ConstraintViolationException →
  Spring DataIntegrityViolationException, traduite en 409 par le service
- ⚠️ `@GeneratedValue(IDENTITY)` → Hibernate exécute l'INSERT dès `save()` et non au
  commit, donc un try/catch autour de `save()` capture bien la violation.
  En passant à SEQUENCE, l'exception partirait au commit et ce catch deviendrait inopérant

## Travail restant (dans l'ordre)
1. Restreindre redirect URIs (actuellement *)
2. Migrer tests vers authorization_code + PKCE (password grant déprécié OAuth 2.1)
3. Prévoir config Docker : remplacer localhost:8081 / localhost:5433 par des noms de service réseau
4. ✅ Test d'intégration sur la contrainte d'unicité ISBN (`BookIsbnUniquenessIT`)
5. ✅ Test d'intégration RBAC avec un JWT réellement signé (`BookRbacIT`)
   → ✅ complété par `KeycloakRealmRolesIT` (étape 3) : le realm émet bien le rôle dans
      `realm_access.roles`, composite ADMIN → USER inclus
6. `MainController.profile` construit un `Map.of(...)` avec des claims potentiellement
   absents → `Map.of` refuse `null`, donc un token valide sans `email` ni `scope`
   provoque un **500** au lieu d'une réponse dégradée. Repéré en écrivant `BookRbacIT`
7. Durcir le compte admin Keycloak (encore admin/admin sur le conteneur local)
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
- 37 tests unitaires (Surefire) + 21 tests d'intégration (Failsafe, `*IT`), couverture
  instructions **90,8 %** (mesuré le 2026-08-22, `mvn verify`, build complet ~1 min 56)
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

## Collections de requêtes
- `postman/Security.postman_collection.json` — versionné, 14 requêtes
  (dossiers Public / Auth / Books), **sans secrets**, auth Bearer portée par la collection
- `postman/Local Dev.postman_environment.json` — **gitignoré**, porte clientSecret +
  password ; modèle versionné dans `...example.json`
- ⚠️ Sélectionner l'environnement « Local Dev » avant de jouer la collection, sinon
  `Get Token` ne peut pas stocker le token
  → le script utilise `pm.environment.set()` et non `pm.collectionVariables.set()` :
     la portée environnement est prioritaire, une valeur vide y masquerait le token
- `requests/*.http` — clients HTTP IntelliJ, **gitignorés** (secrets locaux)

## ⚠️ Points d'attention critiques
- client_secret cKnf6Y0W... = LOCAL SEULEMENT, jamais committer en prod
  → ⚠️ il est **déjà présent dans l'historique git** (3180622, f293a77, b3250e6) :
     l'état courant est propre, mais le secret reste lisible dans le passé.
     Choix assumé pour un Keycloak local ; **à régénérer** avant toute exposition du repo
- password grant = local dev seulement
- localhost:8081 dans issuer-uri = ne fonctionnera pas si Spring Boot containerisé
  → utiliser host.docker.internal ou nom de service Docker
  → même remarque pour localhost:5433 (datasource PostgreSQL)
- JAVA_HOME système (User + Machine) = jdk-21.0.11 → correct, rien à faire
  → mais un processus lancé avant ce réglage peut hériter d'un ancien jdk-17 :
     `mvn compile` passe et `mvn spring-boot:run` échoue en
     UnsupportedClassVersionError (class file version 65.0 vs 61.0)
  → dans ce cas, redémarrer le terminal, ou exporter
     JAVA_HOME="C:/Program Files/Java/jdk-21.0.11" pour la session

## Commandes custom disponibles
- /security-review → review sécurité OAuth2/Keycloak/Spring

## Plan de développement

### Phase 1 — Spring Security + Keycloak (EN COURS)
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
- [ ] Migrer vers authorization_code + PKCE

### Phase 2 — CI, Docker, Azure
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
- [ ] Dockeriser Spring Boot
- [ ] Régler config réseau Keycloak (localhost → service name)
- [ ] Étendre le workflow au deploy
- [ ] Déployer sur Azure (App Service ou Container Apps)

### Phase 3 — IA Générative + RAG
- [ ] Intégrer Azure OpenAI
- [ ] RAG avec Azure AI Search
- [ ] Endpoints IA dans le projet

### Phase 4 — Observabilité
- [ ] OpenTelemetry
- [ ] Traces + métriques sur Azure Monitor