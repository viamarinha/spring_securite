# Projet : springsecurity

## Objectif
Devenir développeur backend moderne — projet démontrable couvrant :
Java 21 · Spring Boot 4 · Azure · IA générative (Azure OpenAI)
RAG avec Azure AI Search · Docker · GitHub Actions
OAuth2/OIDC (Keycloak) · OpenTelemetry · Déploiement Cloud

## Phase actuelle : Phase 1 — Spring Security + Keycloak local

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
- ❌ Aucun rôle métier custom (USER, ADMIN) créé à ce jour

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
- ❌ Pas de JwtAuthenticationConverter → realm_access.roles non mappés
- ❌ Pas de RBAC (.authenticated() uniquement, aucun contrôle de rôle)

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
1. Créer rôles métier USER et ADMIN dans Keycloak → assigner à andriy
2. Implémenter JwtAuthenticationConverter pour mapper realm_access.roles
3. Ajouter contrôle RBAC dans SecurityConfig (.hasRole("ADMIN") etc.)
4. Restreindre redirect URIs (actuellement *)
5. Migrer tests vers authorization_code + PKCE (password grant déprécié OAuth 2.1)
6. Prévoir config Docker : remplacer localhost:8081 / localhost:5433 par des noms de service réseau
7. Test d'intégration sur la contrainte d'unicité ISBN (Testcontainers) — les tests
   actuels simulent la DataIntegrityViolationException via Mockito, la chaîne réelle
   Postgres → Hibernate → Spring Data n'est pas couverte

## Conventions de code
- Java 21, Spring Boot 4, Maven
- Tests : JUnit 5 + Mockito, coverage minimum 80%
- Logs : SLF4J uniquement, jamais System.out
- Commits : conventional commits (feat:, fix:, refactor:, docs:)
- Pas de secrets dans le code ou fichiers versionnés
- Git : brancher pour travailler, puis `merge --no-ff` dans master (pas de PR sur ce projet solo)

## Tests & outillage
- 27 tests, couverture instructions **82 %** (mesuré le 2026-08-18)
- ⚠️ `mvn test` ne génère **pas** le rapport JaCoCo : le goal `report` est bindé sur
  la phase `verify`. Utiliser `mvn verify` (ou `mvn clean install`)
  → rapport HTML dans `target/site/jacoco/index.html`
- `BookMapperTest` instancie directement `new BookMapperImpl()` : le mapping est une
  logique pure, le mocker ne testerait rien
- `BookControllerTest` mocke `BookMapper` pour isoler le contrôleur
- ⚠️ Le projet fixe `junit.jupiter.testinstance.lifecycle.default=per_class`, ce qui
  casse l'isolation des mocks Mockito → forcer `@TestInstance(PER_METHOD)` sur les
  classes de test qui utilisent des mocks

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
- [ ] JwtAuthenticationConverter + rôles USER/ADMIN
- [ ] RBAC sur les endpoints
- [ ] Migrer vers authorization_code + PKCE

### Phase 2 — Docker + GitHub Actions + Azure
- [ ] Dockeriser Spring Boot
- [ ] Régler config réseau Keycloak (localhost → service name)
- [ ] Pipeline GitHub Actions (build, test, deploy)
- [ ] Déployer sur Azure (App Service ou Container Apps)

### Phase 3 — IA Générative + RAG
- [ ] Intégrer Azure OpenAI
- [ ] RAG avec Azure AI Search
- [ ] Endpoints IA dans le projet

### Phase 4 — Observabilité
- [ ] OpenTelemetry
- [ ] Traces + métriques sur Azure Monitor