# Environnement de dev local (mode VS Code)

> Sorti de CLAUDE.md le 2026-12-15. Keycloak et PostgreSQL du poste, procédure de
> reconstruction, collection Postman. Inutile pour `docker compose up`.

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

