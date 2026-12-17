# Application (src/main) — décisions et pièges

> Chargé automatiquement quand on travaille sous `src/main`. Sorti de CLAUDE.md le
> 2026-12-15 ; ce fichier fait foi pour son sujet.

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

