# Projet : springsecurity

## Objectif
Devenir développeur backend moderne — projet démontrable couvrant :
Java 21 · Spring Boot 4 · Azure · IA générative (Azure OpenAI)
RAG avec Azure AI Search · Docker · GitHub Actions
OAuth2/OIDC (Keycloak) · OpenTelemetry · Déploiement Cloud

## Phase actuelle : Phase 1 — Spring Security + Keycloak local

## Chantier en cours
✅ **Chantier OpenAPI + Swagger UI en client PKCE — terminé le 2026-08-24.** Prépare l'API
à recevoir l'UI Angular (qui vivra dans un **dépôt séparé**), sans écrire de front : le
contrat OpenAPI est versionné dans `api/openapi.json`, et Swagger UI devient le premier
client `authorization_code + PKCE` du projet. Détail des 4 étapes plus bas.

✅ Chantier Testcontainers terminé le 2026-08-22 (4 étapes) + CI GitHub Actions.
`docs/plan-testcontainers.md` est **conservé** malgré sa mention « jetable » d'origine :
ses décisions durables sont remontées ici, mais lui seul garde le rationnel des options
écartées et les deux affirmations que le chantier a démenties en cours de route.
En cas de divergence entre les fichiers, **CLAUDE.md fait foi**.

⚠️ **Point bloquant repéré le 2026-08-24** : le mot de passe de `andriy` dans le realm de dev
n'est **pas** `password`, contrairement à ce que ce fichier affirmait. Vérifié sans ambiguïté
(Keycloak répond « Invalid username or password », protection brute force désactivée et
0 échec enregistré, donc aucun verrouillage en cause). Le flow PKCE n'a donc pas pu être
joué de bout en bout en ligne de commande — tout le reste de la chaîne est vérifié.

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
- ⚠️ Utilisateur test : andriy / andriy@test.com — **le mot de passe n'est PAS `password`**
  (vérifié le 2026-08-24 : Keycloak répond « Invalid username or password », sans verrouillage
  brute force en cause). Cette ligne l'affirmait depuis le 2026-08-16 : soit il a été changé
  depuis, soit il n'a jamais été celui-là. Le noter ici quand il sera retrouvé
- ✅ Password grant vérifié (HTTP 200, access_token + refresh_token OK)
- ⚠️ Compte admin Keycloak encore temporaire → à durcir
- ✅ **redirect URIs restreintes (2026-08-24)** — le `*` a disparu des deux clients :
  · `swagger-ui` → `http://localhost:8080/swagger-ui/oauth2-redirect.html`
  · `spring-api-client` → `http://localhost:8080/login/oauth2/code/*`, `webOrigins` sur :8080
  → contre-épreuve faite : une `redirect_uri` non déclarée est rejetée en **400** par
     l'endpoint d'autorisation, celle déclarée passe en **302**
  → sans effet sur le password grant, qui ne consulte jamais les redirect URIs
- ✅ **Client `swagger-ui` (2026-08-24)** : public (`publicClient: true`), standard flow seul,
  `directAccessGrants` désactivé, attribut `pkce.code.challenge.method = S256`
  → ⚠️ créé **à la main** dans le conteneur, et `keycloak/*.json` est gitignoré : après un
     `docker rm`, ce client est à recréer en même temps que le realm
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
- ✅ Entité `Book` (books) + `BookRepository extends JpaRepository<Book, Long>`
- ✅ `ddl-auto: update` → le schéma est généré par Hibernate (pas de migration Flyway/Liquibase)
- ⚠️ `Book.isbn` porte `@Column(unique = true)` : un doublon remonte en
  PSQLException 23505 → Hibernate ConstraintViolationException →
  Spring DataIntegrityViolationException, traduite en 409 par le service
- ⚠️ `@GeneratedValue(IDENTITY)` → Hibernate exécute l'INSERT dès `save()` et non au
  commit, donc un try/catch autour de `save()` capture bien la violation.
  En passant à SEQUENCE, l'exception partirait au commit et ce catch deviendrait inopérant

## Travail restant (dans l'ordre)
1. ✅ **Restreindre redirect URIs** (2026-08-24) — plus de `*` sur aucun client
2. 🟡 **authorization_code + PKCE** — *partiellement* fait (2026-08-24). Le projet a
   désormais un client PKCE réel, `swagger-ui`, et le flow est configuré de bout en bout.
   Mais `KeycloakRealmRolesIT` continue d'utiliser le **password grant**, et c'est délibéré :
   ce test vérifie le *contenu* du token, pas la façon de l'obtenir, et PKCE n'est pas
   scriptable sans navigateur. Ce qui reste à trancher, c'est la collection Postman
3. Prévoir config Docker : remplacer localhost:8081 / localhost:5433 par des noms de service réseau
   → ⚠️ ne pas oublier `app.openapi.oidc-issuer-uri` : il se réfère par défaut à
      `spring.security.oauth2.resourceserver.jwt.issuer-uri`, donc une seule valeur à changer,
      mais l'URL figée dans `api/openapi.json` devra être régénérée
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
- 42 tests unitaires (Surefire) + 24 tests d'intégration (Failsafe, `*IT`), couverture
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
  · `servers` = `http://localhost:8080` — sinon springdoc la dérive de la requête entrante
    (`http://localhost` sous MockMvc, `http://localhost:8080` sur l'app réelle) et
    `OpenApiContractIT` échouerait au hasard. Vérifié : le spec servi par l'application
    réelle est **identique** au fichier commité
  · l'URL de découverte OIDC est au contraire **dérivée** de `app.openapi.oidc-issuer-uri`,
    qui se réfère à l'`issuer-uri` du resource server. La coder en dur créerait une seconde
    source de vérité pour une URL que la dockerisation va changer
- ⚠️ `@Configuration` sur `OpenApiConfig` n'est **pas** décoratif : springdoc récupère la
  définition via `getBeansWithAnnotation`. Sur une classe qui n'est pas un bean, elle serait
  ignorée sans le moindre avertissement
- `/public/ping` porte `@SecurityRequirements` (vide) pour **retirer** l'exigence globale :
  le spec le présente donc en `security: []`, cohérent avec son `permitAll`
- ⚠️ `/swagger-ui/**` et `/v3/api-docs/**` sont en `permitAll` dans `SecurityConfig`. Sans
  cela, `.anyRequest().authenticated()` renverrait 401 sur la page elle-même, donc
  impossible d'atteindre le bouton *Authorize* qui sert justement à obtenir un token.
  Poule et œuf → **le spec est donc public, à restreindre avant toute exposition**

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
- password grant = local dev seulement (mais le projet a désormais un vrai client PKCE,
  `swagger-ui` ; il ne reste que `KeycloakRealmRolesIT` et Postman sur le password grant)
- ⚠️ **Swagger UI et le spec OpenAPI sont accessibles sans authentification** → à restreindre
  avant toute exposition, au même titre que les redirect URIs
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
- [x] Erreurs unifiées en ProblemDetail (RFC 7807)
- [x] Contrat OpenAPI versionné + test anti-dérive (`api/openapi.json`)
- [x] Swagger UI en client public authorization_code + PKCE
- [ ] Migrer la collection Postman vers authorization_code + PKCE (reste en password grant)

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
- [ ] Intégrer Azure OpenAI
- [ ] RAG avec Azure AI Search
- [ ] Endpoints IA dans le projet

### Phase 4 — Observabilité
- [ ] OpenTelemetry
- [ ] Traces + métriques sur Azure Monitor