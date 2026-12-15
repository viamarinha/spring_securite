# Tests (src/test) — décisions et pièges

> Chargé automatiquement quand on travaille sous `src/test`. Sorti de CLAUDE.md le
> 2026-12-15 ; ce fichier fait foi pour son sujet.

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

