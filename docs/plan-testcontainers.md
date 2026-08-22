# Chantier : tests d'intégration avec Testcontainers (+ Cucumber)

> ✅ **Chantier terminé le 2026-08-22** (4 étapes sur 4).
> Ce document était annoncé comme jetable ; il est finalement **conservé comme trace du
> raisonnement**. Les décisions durables sont remontées dans `CLAUDE.md`, qui reste la
> référence de l'état du projet — en cas de divergence, c'est `CLAUDE.md` qui fait foi.
>
> Ce qu'on ne trouve que là : le rationnel des options **écartées**, et deux affirmations
> que le chantier a lui-même démenties en cours de route (la nécessité de `RANDOM_PORT` à la
> décision 5, et le renommage supposé du cœur de Testcontainers 2.x). C'est ce qui justifie
> de le garder : un plan qui ne consigne que ses succès ne réapprend rien.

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
| 3 ✅ | **Un seul** test avec vrai conteneur Keycloak | Couvre le seul risque que l'étape 2 ne couvre pas |
| 4 ✅ | Cucumber par-dessus les scénarios RBAC | Se pose sur du code déjà vert : si ça casse, c'est la glue |

⚠️ **Un workflow GitHub Actions build + test s'intercale avant l'étape 4** (décidé le
2026-08-21, voir Phase 2 de CLAUDE.md). Même argument que la colonne de droite ci-dessus,
appliqué à la CI : elle se pose sur un `master` vert, donc une CI rouge est imputable au
workflow seul. Ajouter Cucumber d'abord donnerait deux causes possibles à un échec.

### Périmètre de l'étape 4 — arbitré le 2026-08-21

Cucumber ne **s'ajoute** pas aux scénarios RBAC, il en **reprend** une partie :

- la matrice `rôle × méthode → statut` part en `Scenario Outline` — c'est là que le tableau
  Gherkin bat six méthodes JUnit écrites à la main, et il redit exactement la table RBAC de
  CLAUDE.md, en exécutable
- les cas 401 (signature d'une clé non publiée, mauvais `iss`, `exp`, non-JWT) **restent en
  Java** : « clé absente du JWKS » n'est pas du langage métier, le passer en Gherkin le
  transformerait en DSL technique sans lecteur
- ⚠️ `BookRbacIT` garde **deux verts de contrôle** (`GET /api/books` en USER → 200, et
  `/api/hello` sans rôle → 200). Sans eux, la classe ne contiendrait plus que des échecs
  attendus : un JWKS jamais joint la laisserait verte, exactement le piège identifié à
  l'étape 2. Ce recouvrement avec la feature est délibéré, pas un oubli

Écarté : dupliquer les 15 scénarios en Gherkin (deux suites sur le même risque, qui
divergent au premier changement de règle sans que rien ne le signale) ; et tout migrer en
Gherkin (supprimerait `BookRbacIT` et ses cas cryptographiques).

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

### Étape 3 — réalisée le 2026-08-21

`KeycloakRealmRolesIT` (`src/test/java/.../config/`), 3 tests, plus le realm de test
`src/test/resources/keycloak/demo-bank-test-realm.json`. `mvn verify` vert : 37 tests
unitaires + 20 IT.

⚠️ **La couverture ne bouge pas : 90,8 %, exactement comme après l'étape 2** (48 instructions
manquées sur 521). C'est le résultat attendu, et il illustre la thèse d'ouverture du chantier
en miroir : cette étape ne couvre aucune ligne neuve — `BookRbacIT` les traverse déjà — elle
couvre un risque que JaCoCo ne sait pas mesurer, la conformité entre ce que le realm **émet**
et ce que le converter **attend**. Juger cette étape au delta de couverture reviendrait à la
déclarer inutile.

Choix faits en écrivant le test, non anticipés dans le plan :

- **Aucun module Testcontainers Keycloak** — la question laissée ouverte dans les prérequis
  est tranchée : le module communautaire (dasniko) est écrit contre l'API Testcontainers 1.x,
  incompatible avec la 2.x du projet. `GenericContainer` + `--import-realm` fait le travail,
  **sans une seule dépendance ajoutée au pom**. Confirmé au passage : en 2.x seuls les
  *modules* ont été renommés, le cœur (`GenericContainer`, `MountableFile`, `Wait`) n'a pas
  changé de package.
- ⚠️ **Keycloak démarré dans un bloc statique, pas par `@Container`** — sinon le test échoue
  en `Mapped port can only be obtained after the container is started`. Cause : le projet fixe
  `junit.jupiter.testinstance.lifecycle.default=per_class`, et en PER_CLASS JUnit instancie la
  classe de test **avant** les callbacks `beforeAll`. `SpringExtension.postProcessTestInstance`
  charge donc le contexte — et résout `@DynamicPropertySource` — avant que
  `TestcontainersExtension.beforeAll` n'ait démarré quoi que ce soit. Un bloc statique, lui,
  s'exécute au chargement de la classe : il précède tout callback, quelle que soit la lifecycle.
  → Les deux étapes précédentes échappaient au piège **par accident** : Postgres passe par
     `@ServiceConnection`, dont le démarrage est délégué au cycle de vie de Spring Boot et non
     à l'extension JUnit ; et le `@DynamicPropertySource` de `BookRbacIT` lit `LocalJwksServer`,
     un champ statique déjà initialisé. C'est la deuxième victime connue de ce réglage, après
     l'isolation des mocks Mockito.
- ⚠️ **Keycloak dérive le claim `iss` de l'URL de la requête** (aucun `KC_HOSTNAME` fixé) :
  l'`issuer-uri` de Spring et l'URL du token endpoint sont donc produits par la **même**
  méthode `issuerUri()`. Deux constructions séparées du même URI donneraient un 401 imputé à
  tort au realm.
- **Wait strategy sur l'endpoint de découverte OIDC, pas sur le port** : le port écoute avant
  que l'import du realm ne soit terminé.
- **Client `publicClient: true` dans le realm de test** : le password grant ne réclame alors
  aucun `client_secret`. La décision 3 (versionnable, sans secret) est donc tenue sans avoir à
  inventer un faux secret qui ressemblerait à un vrai.
- ⚠️ **Aucun commentaire possible dans le JSON du realm** : l'import Keycloak échoue sur tout
  champ inconnu (`Unrecognized field ... not marked as ignorable`), y compris un `_comment`
  ajouté pour documenter le fichier. La documentation vit donc dans l'en-tête de l'IT.
- **Trois tests, pas un** : le premier lit `realm_access.roles` dans un vrai token andriy et
  prouve le composite ADMIN → USER ; les deux autres rejouent PUT avec andriy (200) et marie
  (403). Même argument qu'à l'étape 2 : sans la contre-épreuve marie, un token vide ou mal
  récupéré ferait échouer le 200, mais rien ne prouverait que les rôles émis sont
  *discriminants*.
- **Password grant pour obtenir le token** : déprécié en OAuth 2.1 (travail restant n° 2 de
  CLAUDE.md) mais seul flow scriptable sans navigateur. Ce test vérifie le *contenu* du token,
  pas la façon de l'obtenir — la migration PKCE ne le concernera pas.
- ⚠️ **Piège d'outillage** : `mvn verify -Dtest=KeycloakRealmRolesIT` fait ramasser la classe
  par **Surefire**, dont `-Dtest` écrase les includes par défaut — l'isolation apportée par
  Failsafe est court-circuitée. Pour ne jouer qu'un seul IT :
  `-Dit.test=KeycloakRealmRolesIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false`.

Raison du découpage : Testcontainers et Cucumber sont deux nouveautés simultanées. En
les introduisant ensemble, un échec a trois causes possibles (conteneur, import de realm,
glue Cucumber) sans moyen de les distinguer.

### Étape 4 — réalisée le 2026-08-22

`books-rbac.feature` (6 scénarios / 30 pas) plus la glue dans
`src/test/java/.../cucumber/` : `BookRbacCucumberIT` (suite), `CucumberSpringConfiguration`
(contexte) et `BookRbacStepDefinitions`. `BookRbacIT` tombe de 15 à 10 tests.
`mvn verify` vert : 37 unitaires + **21** IT, build complet ~1 min 56.

⚠️ **Couverture inchangée : 90,8 %**, aux 48 instructions manquées près — exactement comme
à l'étape 3, et pour la même raison. Deuxième étape consécutive dont le bénéfice n'est pas
mesurable par JaCoCo : ici ce n'est pas un risque qui est couvert, c'est la *lisibilité* de
règles qui étaient déjà testées.

Choix faits en écrivant les scénarios, non anticipés dans le plan :

- ⚠️ **`@Testcontainers` et `@Container` ne fonctionnent pas sous le moteur Cucumber** — ce
  sont des extensions JUnit **Jupiter**, et les scénarios ne tournent pas sur Jupiter.
  Annoté, le conteneur ne démarre tout simplement jamais. D'où un `static { POSTGRES.start(); }`,
  soit la même conclusion qu'à l'étape 3 atteinte par un chemin différent : là c'était
  l'ordre des callbacks en lifecycle PER_CLASS, ici c'est le moteur d'exécution.
  → `@ServiceConnection` et `@DynamicPropertySource` continuent de marcher : ils relèvent du
     TestContext Framework, que `cucumber-spring` utilise comme n'importe quel test Spring.
     C'est la ligne de partage à retenir — **TestContext oui, extensions Jupiter non**
- **Gherkin en français, annotations de glue en anglais** : les deux langues sont
  indépendantes, Cucumber confronte le texte du pas à l'expression de l'annotation sans
  regarder le mot-clé. Les annotations localisées (`io.cucumber.java.fr.*`) existent mais
  n'apportent rien et multiplient les noms à orthographier exactement.
- **La table d'exemples ne contient jamais `ADMIN` seul**, toujours `USER,ADMIN` : c'est le
  composite Keycloak rendu visible. Une colonne `ADMIN` seule décrirait un token que le
  realm n'émet pas.
- ⚠️ **`@SelectPackages("features")`, pas `@SelectClasspathResource`** : un répertoire du
  classpath est un « package » pour JUnit, et Cucumber émet sinon un avertissement à chaque
  exécution.
- **Un `default -> throw` dans le `switch` des actions** : un libellé inconnu dans la table
  doit casser bruyamment. Sans lui, le pas ne ferait rien et l'échec surviendrait au pas
  suivant sur un `response` nul, loin de la vraie cause.
- **Invariant vérifié explicitement** : `mvn test` reste à 37 tests, sans Docker. Le suffixe
  `IT` de la suite la place hors des includes de Surefire (`*Test`) — sans quoi les
  scénarios auraient démarré un conteneur Postgres dès `mvn test`.
- ⚠️ **Ce que Cucumber n'apporte pas ici** : aucune couverture neuve, et un contexte Spring
  de plus (donc un quatrième conteneur Postgres, ~5 s). Ce qu'il apporte : la table RBAC de
  CLAUDE.md cesse d'être une documentation qu'on espère à jour pour devenir la source
  exécutée. Ajouter une règle, c'est ajouter une ligne au tableau.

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

⚠️ **Cette décision repose sur une hypothèse encore non vérifiée** : que la suite passe sur
un clone neuf, « comme dans GitHub Actions en Phase 2 ». À ce jour rien ne le prouve — elle
n'a jamais tourné ailleurs que sur le poste de dev, et chaque test ajouté empile du code sur
cette hypothèse. C'est l'argument principal pour avancer la CI avant l'étape 4.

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
  pour qui suit une doc/tuto écrit sur Testcontainers 1.x
  → ✅ tranché à l'étape 3 : le renommage ne touche que les *modules*, pas le cœur
     (`GenericContainer`, `MountableFile`, `Wait` n'ont pas bougé). Et **aucun module Keycloak
     n'a été ajouté** : le module communautaire est en 1.x, donc inutilisable ici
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
  → depuis l'étape 3, `mvn verify` démarre aussi un Keycloak (~30 s à lui seul, build complet
     ~1 min 20). C'est le prix assumé du seul test qui couvre le contrat realm ↔ converter
- Testcontainers démarre un conteneur supplémentaire, **Ryuk**, qui détruit les conteneurs de
  test si le build est tué brutalement. Ce n'est pas une fuite
- Option `testcontainers.reuse.enable` volontairement **non activée** : elle échange de la
  propreté contre de la vitesse, mauvais compromis pendant l'apprentissage du mécanisme

## État au moment de l'ouverture du chantier

- `master` propre, 37 tests verts, 86 % de couverture instructions (`mvn verify`, 2026-08-19)
- Conteneurs de dev : `postgres-local` (postgres:17, port 5433) et `keycloak-local`
  (quay.io/keycloak/keycloak:26.6.4, port 8081)
- Aucune ligne de test d'intégration écrite à ce stade