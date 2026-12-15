# Historique du projet

> Sorti de CLAUDE.md le 2026-12-15. Chantiers terminés, travail déjà fait, points
> d'attention et leur genèse. Rien ici ne décrit un état à surveiller : l'état est dans
> CLAUDE.md, les mécanismes dans les CLAUDE.md de répertoire et les fiches `docs/*.html`.

## Chantiers terminés et fiches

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


## Travail restant (liste close, état au 2026-08-27)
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


## Phase 1 — Spring Security + Keycloak (TERMINÉE)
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

