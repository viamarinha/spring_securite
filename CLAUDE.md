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
- ✅ Démarrage vérifié (2026-08-16) : /public/ping → 200, /api/profile sans token → 401
- ✅ Indentation YAML corrigée (le bloc datasource était sous logging au lieu de spring)
- ❌ Pas de JwtAuthenticationConverter → realm_access.roles non mappés
- ❌ Pas de RBAC (.authenticated() uniquement, aucun contrôle de rôle)
- ⚠️ Mot de passe DB en clair dans application.yml (fichier versionné) → à externaliser

## État PostgreSQL
- ✅ Conteneur Docker postgres-local (image postgres:17) → port hôte **5433**
- ✅ Base demo_db · utilisateur demo · volume de données persistant
- ✅ spring-boot-starter-data-jpa ajouté au pom.xml (HikariCP + Hibernate)
- ✅ Connexion validée : HikariPool-1 - Added connection PgConnection
- ⚠️ **Le port 5432 est occupé par un service Windows natif `postgresql-x64-13`**
  → il masque le conteneur Docker et provoque un faux « authentification échouée
     pour l'utilisateur demo » (c'est le PG 13 qui répond, il n'a pas ce rôle)
  → d'où le choix du port 5433 ; ne pas revenir à 5432
- ❌ Aucune entité JPA / repository pour l'instant (0 JPA repository interfaces)

## Travail restant (dans l'ordre)
1. Externaliser le mot de passe DB hors de application.yml (variable d'env)
2. Créer rôles métier USER et ADMIN dans Keycloak → assigner à andriy
3. Implémenter JwtAuthenticationConverter pour mapper realm_access.roles
4. Ajouter contrôle RBAC dans SecurityConfig (.hasRole("ADMIN") etc.)
5. Restreindre redirect URIs (actuellement *)
6. Migrer tests vers authorization_code + PKCE (password grant déprécié OAuth 2.1)
7. Prévoir config Docker : remplacer localhost:8081 / localhost:5433 par des noms de service réseau

## Conventions de code
- Java 21, Spring Boot 4, Maven
- Tests : JUnit 5 + Mockito, coverage minimum 80%
- Logs : SLF4J uniquement, jamais System.out
- Commits : conventional commits (feat:, fix:, refactor:, docs:)
- Pas de secrets dans le code ou fichiers versionnés

## ⚠️ Points d'attention critiques
- client_secret cKnf6Y0W... = LOCAL SEULEMENT, jamais committer en prod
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