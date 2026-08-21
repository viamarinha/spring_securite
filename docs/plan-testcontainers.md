# Chantier : tests d'intégration avec Testcontainers (+ Cucumber)

> Document **de travail**, à supprimer une fois le chantier terminé.
> L'état stable du projet reste dans `CLAUDE.md` — ne rien dupliquer ici.

Ouvert le 2026-08-19. Couvre les points 4 et 5 du « Travail restant » de CLAUDE.md.

## Pourquoi ce chantier

Les 37 tests actuels (86 % de couverture) ne traversent **aucune** chaîne réelle :

- `BookControllerTest` injecte les authorities via `jwt().authorities(...)` → la chaîne
  Keycloak → JWT signé → `KeycloakRealmRoleConverter` → `AuthorizationFilter` n'est
  jamais exécutée de bout en bout
- `BookServiceImplTest` simule la `DataIntegrityViolationException` avec Mockito → la
  chaîne Postgres (23505) → Hibernate → Spring Data n'est jamais exécutée

La couverture de 86 % masque donc deux trous structurels, pas des lignes non testées.

## Séquencement retenu

| Étape | Contenu | Pourquoi dans cet ordre |
|-------|---------|-------------------------|
| 1 ✅ | Conteneur Postgres + test ISBN réel | Le plus simple ; valide que Testcontainers démarre sur la machine avant d'empiler le reste |
| 2 ✅ | JWT forgés + JWKS local → scénarios RBAC | Couvre le converter et les règles de `SecurityConfig` sans conteneur Keycloak |
| 3 | **Un seul** test avec vrai conteneur Keycloak | Couvre le seul risque que l'étape 2 ne couvre pas |
| 4 | Cucumber par-dessus les scénarios RBAC | Se pose sur du code déjà vert : si ça casse, c'est la glue |

### Étape 1 — réalisée le 2026-08-20

`BookIsbnUniquenessIT` (`src/test/java/.../service/`), 2 tests, `mvn verify` vert avec un
vrai conteneur `postgres:17`. Choix faits en écrivant le test, non anticipés dans le plan :

- **`@DataJpaTest` + `@Import(BookServiceImpl.class)`, pas `@SpringBootTest`** : suffisant
  pour charger JPA + le service réel, sans déclencher l'auto-config OAuth2 resource server
  (qui résoudrait `issuer-uri` contre un Keycloak local absent à cette étape). Confirme que
  le découplage Postgres / Keycloak du séquencement tient aussi au niveau du test, pas
  seulement au niveau applicatif.
- **`@AutoConfigureTestDatabase(Replace.NONE)` obligatoire** avec `@ServiceConnection` :
  sans elle, `@DataJpaTest` substitue une base embarquée et ignore le conteneur.
- ⚠️ **`@Transactional(NOT_SUPPORTED)` nécessaire même sans HTTP** — extension de la
  décision 5 ci-dessous. Avec la transaction partagée que `@DataJpaTest` applique par
  défaut, le test `update()` passait à tort : l'entité relue par `findById` reste managée
  dans le même `EntityManager`, et `repository.save()` sur une entité déjà managée ne fait
  que copier l'état (`merge`) — Hibernate diffère l'`UPDATE` réel au prochain flush, qui
  n'arrivait jamais avant la fin (rollback) du test. En production ce risque n'existe pas :
  chaque `repository.save()` hors contexte transactionnel explicite ouvre et commit sa
  propre transaction (Spring Data), donc le flush est synchrone. Mais dans un test qui
  enveloppe tout dans une transaction partagée, cette différence de timing masque le bug
  qu'on cherche justement à révéler. Donc pas de rollback automatique → nettoyage manuel.
- **Nettoyage : `TRUNCATE TABLE books RESTART IDENTITY` via `JdbcTemplate`** en `@BeforeEach`,
  conforme à la décision 5 — qui s'applique donc aussi à ce test service-level, pas
  seulement à la future suite HTTP comme le plan le laissait entendre à l'écriture.

### Étape 2 — réalisée le 2026-08-21

`BookRbacIT` (`src/test/java/.../controller/`), 15 tests, plus le support réutilisable
`src/test/java/.../support/` (`JwtForger` + `LocalJwksServer`). `mvn verify` vert :
37 tests unitaires + 17 IT, couverture instructions **90,8 %** (86 % avant l'étape).
`KeycloakRealmRoleConverter` et `SecurityConfig` passent à **100 %** — c'était le trou visé.

Choix faits en écrivant le test, non anticipés dans le plan :

- ⚠️ **MockMvc suffit, `RANDOM_PORT` n'était pas nécessaire** — correction de la décision 5,
  qui affirmait « il *faut* passer par du vrai HTTP, sinon la chaîne de filtres de sécurité
  n'est pas traversée ». C'est faux : `@AutoConfigureMockMvc` branche `springSecurityFilterChain`
  devant le `DispatcherServlet`, donc tous les filtres s'exécutent réellement. Ce que MockMvc
  ne fournit pas, c'est le conteneur servlet (parsing HTTP, connecteur) — sans rapport avec
  ce qui est testé ici. Bénéfice collatéral : la requête reste sur le thread du test, donc
  le piège « `@Transactional` ne rollback pas » de la décision 5 ne se pose même pas. Le
  nettoyage par TRUNCATE est conservé quand même (cohérence avec l'étape 1, et robuste si
  un futur test passe en `RANDOM_PORT`).
- **Conteneur Postgres présent malgré le « sans conteneur » du tableau** : ce dernier visait
  le conteneur *Keycloak*. `@SpringBootTest` charge le contexte complet, donc JPA, donc une
  datasource est indispensable — autant la prendre réelle, le conteneur est déjà maîtrisé.
- **Deux clés RSA, pas une** : la seconde n'est jamais publiée dans le JWKS. Elle sert à
  forger un token aux claims parfaits mais signé par une clé inconnue. Sans ce cas, rien ne
  distingue « la signature est vérifiée » de « le contenu du token est cru sur parole ».
- **Un troisième forgeur avec le même signataire mais un autre `iss`** : isole la
  vérification de l'issuer de celle de la signature. Les deux échouent en 401, mais pour
  des raisons différentes — un seul test ne le montrerait pas.
- **Ce qui rend ces tests non-triviaux** : dans la même classe, `tokenWithRoles("USER")`
  donne 200 et la clé non publiée donne 401. Si le JWKS n'était jamais joint, *tous* les
  cas tomberaient en 401 et la classe serait verte pour la mauvaise raison. La coexistence
  de verts discriminants et de 401 est la preuve que la chaîne est réellement exercée.
- **`/api/hello` avec un token sans rôle → 200, quand `/api/books` → 403** : matérialise la
  différence entre `.anyRequest().authenticated()` et une règle `hasRole`, avec le *même* token.

Découverte au passage, **hors périmètre de cette étape** : `MainController.profile` construit
un `Map.of(...)` à partir de claims potentiellement absents. `Map.of` refuse les valeurs
`null` → un token valide sans `email` ou sans `scope` produirait un **500**, pas un 200
dégradé. Non corrigé ici (l'étape porte sur le RBAC) ; `JwtForger` émet donc `email` et
`scope` comme le fait Keycloak. À traiter séparément.

Raison du découpage : Testcontainers et Cucumber sont deux nouveautés simultanées. En
les introduisant ensemble, un échec a trois causes possibles (conteneur, import de realm,
glue Cucumber) sans moyen de les distinguer.

## Décisions et rationnel

### 1. Token : JWT forgé + JWKS local, pas de `JwtDecoder` mocké

Trois options ont été écartées ou retenues :

- ❌ **Coller un vrai token capturé** — il porte un `exp` (le token de marie inspecté le
  2026-08-19 expirait le jour même). Le test passerait aujourd'hui et échouerait demain,
  avec un 401 sans explication
- ❌ **Mocker le `JwtDecoder`** — court-circuite précisément la partie à couvrir. Revient
  à une version plus lente de ce que `jwt().authorities(...)` fait déjà
- ✅ **Forger un JWT réellement signé + exposer un faux endpoint JWKS** — paire RSA générée
  dans le test, claims identiques à ceux de Keycloak, clé publique servie en local et
  déclarée comme JWKS de l'`issuer-uri`

Ce que l'option retenue teste réellement : validation de signature, vérification de `iss`
et `exp`, `KeycloakRealmRoleConverter`, `AuthorizationFilter` et les `hasRole` de
`SecurityConfig`. Bonus : elle permet de forger des cas qu'un vrai Keycloak refuserait de
produire (token expiré, `realm_access` malformé, signature invalide) — donc **meilleure**
qu'un vrai Keycloak pour couvrir les branches défensives du converter (lignes 37 et 43).

### 2. Un seul test avec un vrai conteneur Keycloak

Limite assumée de la décision 1 : elle teste le code contre *notre idée* de ce que Keycloak
émet. Si le mapper de rôles est modifié dans la console Keycloak, les tests restent verts
et la production casse.

D'où **un** test conteneurisé, au rôle unique : vérifier que le realm émet bien le rôle
dans `realm_access.roles`. Tout le reste en JWT forgé — on couvre le risque réel sans payer
un démarrage de Keycloak sur chaque scénario.

### 3. Realm de test versionné dans `src/test/resources`

`keycloak/demo-bank-realm.json` est **gitignoré** (il contient le `client_secret` en clair).
Un test qui pointerait dessus passerait en local et échouerait sur un clone neuf comme dans
GitHub Actions en Phase 2.

→ Créer un realm de test réduit au nécessaire (le client, les rôles USER/ADMIN, deux users),
sans secret réel. Artefact jetable, donc versionnable. Bénéfice pédagogique : il documente
la configuration Keycloak minimale exigée par l'application.

### 4. Schéma généré par Hibernate, aucun DDL écrit à la main

L'application est en `ddl-auto: update`. Écrire en plus un script de création de tables
créerait **deux sources de vérité** pour le schéma, qui divergeraient au premier champ
ajouté — le test deviendrait vert sur un schéma qui n'est pas celui de l'application.

Laisser Hibernate générer le schéma vérifie au passage que `@Column(unique = true)` produit
bien une vraie contrainte en base. Les données de départ passent par le repository dans un
`@BeforeEach` (plus lisible qu'un `insert into`).

### 5. Isolation par nettoyage de tables, pas par `@Transactional`

⚠️ `@Transactional` sur un `@SpringBootTest(webEnvironment = RANDOM_PORT)` **ne rollback pas**
ce que fait le contrôleur : la requête HTTP est traitée sur un autre thread, une autre
connexion, une autre transaction. Le rollback s'exécute, ne défait rien, et le test suivant
trouve des données parasites.

~~Or il *faut* passer par du vrai HTTP, sinon la chaîne de filtres de sécurité n'est pas
traversée et le RBAC n'est pas testé.~~ → **faux, corrigé à l'étape 2** : `@AutoConfigureMockMvc`
exécute bel et bien toute la chaîne de filtres. Le piège ci-dessus reste réel, mais il ne
concerne que `RANDOM_PORT`, qui s'est avéré inutile ici.

⚠️ Second piège, spécifique au test ISBN : il provoque **volontairement** une violation de
contrainte. Dès qu'un statement échoue, Postgres passe la transaction en état *aborted* et
refuse toute commande suivante jusqu'au rollback — une stratégie à transaction partagée
s'écroule précisément sur ce scénario.

| Approche | Isolation | Coût |
|----------|-----------|------|
| Conteneur neuf par classe | Totale | ~2-4 s par classe |
| **Conteneur unique + TRUNCATE** ✅ | Bonne | Quasi nul |
| `@Transactional` | Uniquement sans HTTP (repository pur) | Nul |

### 6. Mêmes images, conteneurs distincts

Testcontainers démarre `postgres:17` et `quay.io/keycloak/keycloak:26.6.4` — les tags
exacts utilisés en dev — mais **ne réutilise pas** `postgres-local` ni `keycloak-local`.

⚠️ Point critique : le nettoyage par TRUNCATE sur `postgres-local:5433` **effacerait la base
de dev `demo_db`** à chaque `mvn verify`. Avec Testcontainers la question ne se pose pas.

Autres conséquences : ports aléatoires (donc aucun conflit avec le 5433, ni avec le
PostgreSQL 13 natif de Windows sur le 5432), et tests exécutables en CI où
`postgres-local` n'existe pas.

→ Le câblage passe donc par `@ServiceConnection` (Postgres) et `@DynamicPropertySource`
(issuer-uri Keycloak) : les ports n'étant connus qu'au démarrage du conteneur, ils doivent
être injectés à l'exécution. **Aucun `localhost:5433` ni `localhost:8081` dans le code de test.**

## Prérequis techniques identifiés

- `spring-boot-starter-test` **manque** : le pom n'a que `spring-boot-starter-webmvc-test`
  (version découpée de Boot 4), donc `@SpringBootTest` n'est pas utilisable en l'état
  → résolu à l'étape 1 via `spring-boot-starter-data-jpa-test` (amène `spring-boot-starter-test`
     + `spring-boot-starter-jdbc-test` transitivement), suffisant pour `@DataJpaTest`
- `maven-failsafe-plugin` **manque** : sans lui les tests d'intégration tombent dans Surefire,
  mélangés aux tests unitaires, et rallongent chaque `mvn test` du démarrage des conteneurs
  → ajouté, sans version explicite (gérée par `spring-boot-starter-parent`)
- ✅ BOM Testcontainers **2.0.5**, géré par `spring-boot-dependencies` 4.1.0, aucune version à
  épingler manuellement
- ⚠️ **Testcontainers 2.x renomme ses modules** avec le préfixe `testcontainers-` :
  `org.testcontainers:junit-jupiter` → `org.testcontainers:testcontainers-junit-jupiter`,
  `org.testcontainers:postgresql` → `org.testcontainers:testcontainers-postgresql`. Piège
  pour qui suit une doc/tuto écrit sur Testcontainers 1.x (module Keycloak de l'étape 3 à
  vérifier au même titre)
- ⚠️ `PostgreSQLContainer` (package `org.testcontainers.postgresql`, le nouveau en 2.x)
  n'est **plus générique** (l'ancien pattern auto-référencé `<SELF extends
  PostgreSQLContainer<SELF>>` a disparu) → déclarer `PostgreSQLContainer postgres = ...`,
  pas `PostgreSQLContainer<?>`
- ⚠️ Boot 4 déplace les annotations de test slice dans des packages dédiés à l'artefact :
  `@DataJpaTest` est dans `org.springframework.boot.data.jpa.test.autoconfigure`,
  `@AutoConfigureTestDatabase` dans `org.springframework.boot.jdbc.test.autoconfigure`
  (plus le classique `org.springframework.boot.test.autoconfigure.*` de Boot ≤3)
- ⚠️ Docker devient nécessaire pour `mvn verify`. Raison de plus pour mettre ces tests sous
  Failsafe : `mvn test` doit rester utilisable sans Docker
- Testcontainers démarre un conteneur supplémentaire, **Ryuk**, qui détruit les conteneurs de
  test si le build est tué brutalement. Ce n'est pas une fuite
- Option `testcontainers.reuse.enable` volontairement **non activée** : elle échange de la
  propreté contre de la vitesse, mauvais compromis pendant l'apprentissage du mécanisme

## État au moment de l'ouverture du chantier

- `master` propre, 37 tests verts, 86 % de couverture instructions (`mvn verify`, 2026-08-19)
- Conteneurs de dev : `postgres-local` (postgres:17, port 5433) et `keycloak-local`
  (quay.io/keycloak/keycloak:26.6.4, port 8081)
- Aucune ligne de test d'intégration écrite à ce stade