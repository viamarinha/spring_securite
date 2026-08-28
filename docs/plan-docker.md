# Chantier : dockerisation (image applicative + environnement compose)

> ✅ **Chantier terminé le 2026-08-27** (5 étapes sur 5). Couvre le point 3 du « Travail restant » de
> `CLAUDE.md` (« Prévoir config Docker ») et les deux premières cases non cochées de la
> Phase 2.
>
> Même statut que `docs/plan-testcontainers.md` : ce document garde le rationnel des options
> **écartées** et les affirmations que le chantier démentira en cours de route. Les décisions
> durables remontent dans `CLAUDE.md`, qui reste la référence de l'état du projet — en cas de
> divergence, **c'est `CLAUDE.md` qui fait foi**.

## Pourquoi ce chantier

La raison affichée jusqu'ici était « préparer le déploiement Azure ». Elle est vraie mais
secondaire. La vraie raison est plus immédiate :

**Personne d'autre que le poste de dev ne peut lancer ce projet.**

C'est écrit noir sur blanc dans la section « Reconstruire l'environnement de dev » de
`CLAUDE.md` : *un clone neuf n'a que le code*. Tout ce qui porte un secret est gitignoré et
ne suit donc pas le dépôt — `keycloak/demo-bank-realm.json`, `keycloak/dev-credentials.txt`,
`.env`. Démarrer exige une procédure manuelle en 5 étapes, avec des mots de passe que le
clone ne contient pas.

Conséquences concrètes, indépendantes d'Azure :

- le dépôt est public sur GitHub (`viamarinha/spring_securite`) et **n'est pas exécutable
  par un visiteur** — un projet qu'on raconte, pas un projet qu'on fait tourner ;
- l'hypothèse « ça marche ailleurs » n'est vérifiée que pour la **suite de tests** (le
  workflow GitHub Actions du 2026-08-22, cf. décision 3 de `plan-testcontainers.md`), jamais
  pour l'**application** ;
- la CI ne peut pas être étendue au *deploy* sans image.

L'objectif du chantier tient donc en une ligne de commande : **`git clone && docker compose up`
doit suffire**. Le `Dockerfile` seul n'y suffit pas — c'est le compose qui porte cette valeur.

⚠️ Corollaire, et c'est le point dur : cela oblige à **un realm de dev versionné sans
secret**, puisque celui d'aujourd'hui est gitignoré. Voir décision 4.

## Séquencement retenu

| Étape | Contenu | Pourquoi dans cet ordre |
|-------|---------|-------------------------|
| 1 | `.dockerignore` | Avant le premier `docker build`, pas après : il protège le contexte de build dès la première tentative (décision 3) |
| 2 | `Dockerfile` multi-stage + build de l'image | Isolable : « l'image se construit et le process démarre » se prouve sans réseau ni base |
| 3 | Realm de dev versionné sans secret | Débloque le compose ; sujet en soi, à ne pas mêler au reste |
| 4 | `application-docker.yml` + `docker-compose.yml` | Le câblage réseau, là où se trouve le seul vrai piège (décision 6) |
| 5 | Vérification de bout en bout depuis un clone neuf | Ce que le chantier prétend livrer — donc à prouver, pas à supposer |

Même argument qu'au chantier Testcontainers : introduire l'image et le réseau ensemble
donnerait deux causes possibles à un échec, sans moyen de les distinguer. Un `Dockerfile`
qui produit une image démarrable est vérifiable seul ; le 401 dû à un `iss` mal aligné n'a
rien à voir avec lui et ne doit pas pouvoir lui être imputé.

⚠️ L'étape 5 n'est pas décorative. C'est la seule qui teste la thèse d'ouverture, et elle
doit se faire dans un **clone réellement neuf** (`git clone` dans un répertoire temporaire),
pas dans le répertoire de travail — qui contient `.env` et `keycloak/`, donc masquerait
exactement ce que le chantier veut corriger.

### Étape 1 — réalisée le 2026-08-27

`.dockerignore`, en **liste blanche** : `*` exclut tout, puis `!pom.xml`, `!mvnw`, `!.mvn`,
`!src` réintroduisent ce dont le build a besoin.

Choix fait en écrivant le fichier, non anticipé dans le plan :

- **Liste blanche et non liste noire.** La décision 3 justifiait le fichier par les trois
  secrets à exclure, ce qui suggérait de les nommer. Mais une liste noire ne protège que ce
  qu'on a pensé à nommer, alors que la menace est un fichier *futur* — le prochain `.env.local`
  ou export de realm. La liste blanche protège aussi ce qui sera ajouté au dépôt demain.
- **Contre-épreuve faite**, dans l'esprit du chantier précédent : une image jetable
  (`FROM busybox` + `COPY . /ctx` + `find`) affiche le contenu réel du contexte de build.
  Résultat : `pom.xml`, `mvnw`, `.mvn/`, `src/` — et rien d'autre. Ni `.env`, ni `keycloak/`,
  ni `.git`, ni `target/`. Sans cette vérification, un `.dockerignore` silencieusement
  inopérant serait indiscernable d'un `.dockerignore` correct.

### Étape 2 — réalisée le 2026-08-27

`Dockerfile` multi-stage. Image construite, et démarrage vérifié.

Choix et découvertes non anticipés dans le plan :

- ⚠️ **`mvnw` était enregistré dans git en mode `100644`, sans bit exécutable** — premier
  build en échec sur `exit 126` (« trouvé mais pas exécutable »). Séquelle du développement
  initial sous Windows, où ce bit n'est pas suivi par git. Donc `./mvnw` n'a **jamais**
  fonctionné sur un clone Linux, y compris celui du poste actuel.
  → pourquoi rien ne l'avait détecté : le workflow GitHub Actions appelle `mvn` (le Maven du
     runner) et non `./mvnw` (`build.yml:60`). Le wrapper est versionné mais n'est exécuté
     par personne
  → corrigé **à deux endroits volontairement** : le mode dans le dépôt, et un `chmod +x`
     défensif dans le Dockerfile — un contexte de build ne préserve pas nécessairement les
     permissions, et l'échec est muet
  → c'est la première illustration de la thèse d'ouverture : le projet n'avait jamais été
     construit ailleurs que sur ce poste, dans les conditions de ce poste
- ⚠️ **Le point d'entrée n'est pas `java -jar`.** L'extraction en couches produit un jar
  **éclaté** (répertoires `BOOT-INF/`, `META-INF/`, `org/`), pas un fichier `.jar`. Lu dans
  le manifeste réel plutôt que supposé :
  `Main-Class: org.springframework.boot.loader.launch.JarLauncher`
  → ⚠️ le segment `.launch` date de Boot 3.2. L'ancien `org.springframework.boot.loader.JarLauncher`,
     omniprésent dans les exemples en circulation, ne résout plus
  → java le trouve sur le classpath par défaut (le répertoire courant), d'où un ENTRYPOINT
     sans `-cp`
- **Le découpage en couches est mesuré, pas supposé** : `dependencies` 63,2 Mo,
  `spring-boot-loader` 696 Ko, `snapshot-dependencies` 4,1 Ko, `application` **221 Ko**.
  Un commit applicatif invalide donc 221 Ko au lieu des 61 Mo du fat jar
- ⚠️ **`docker image ls` affiche une taille trompeuse** : 575 Mo, contre **164 Mo** rapportés
  par `docker image inspect`. L'écart n'est pas une erreur — BuildKit produit par défaut des
  manifestes d'attestation, et `ls` additionne l'ensemble du contenu. La taille réelle pour
  la plateforme locale est celle d'`inspect` : 110 Mo de base `eclipse-temurin:21-jre` + 54 Mo
  d'application
- **`-Dmaven.test.skip=true` et non `-DskipTests`** : le second compile quand même les tests,
  donc résout toutes les dépendances de test pour rien. Les jouer ici serait de toute façon
  impossible (Testcontainers exige un démon Docker, absent du conteneur de build) et redondant
  avec `mvn verify` et la CI

**Démarrage vérifié** — `docker run` sans base ni Keycloak :

```
Starting SpringsecurityApplication v0.0.1-SNAPSHOT using Java 21.0.12
  with PID 1 (/app/BOOT-INF/classes started by spring in /app)
The following 1 profile is active: "dev"
Tomcat initialized with port 8080 (http)
HikariPool-1 - Starting...
Caused by: java.net.ConnectException: Connection refused
```

Ce qui est prouvé par cet échec, et qui ne l'aurait pas été par un démarrage réussi :
le launcher résout, le jar éclaté est complet, le process tourne en `spring` (uid 999) et
non root, le profil `dev` est bien celui par défaut, et l'application échoue **sur le réseau**
— `localhost:5433` depuis le conteneur — et non sur un défaut d'empaquetage.

⚠️ **Découverte qui corrige une note de `CLAUDE.md`** : c'est la **base** qui tue le
démarrage, pas Keycloak. `CLAUDE.md` affirme qu'« une base absente se voit plus tard, un
Keycloak absent tue le boot ». C'est vrai en profil `prod` (`ddl-auto: validate` sur un
schéma déjà là), mais faux en `dev` : avec `ddl-auto: update`, Hibernate doit joindre la base
au démarrage pour générer le schéma, et HikariCP échoue en *fail-fast* avant même que le
`NimbusJwtDecoder` ne soit sollicité.
→ conséquence directe sur l'étape 4 : le compose a besoin d'un `condition: service_healthy`
   sur **les deux** services, pas seulement sur Keycloak comme le supposait la décision 7

### Étape 3 — réalisée le 2026-08-27

`docker/keycloak/demo-bank-realm.json` — 2 clients, 2 utilisateurs, 2 rôles, **aucun secret**.

Choix faits en écrivant le fichier, non anticipés dans le plan :

- **Placé dans `docker/keycloak/` et non dans `keycloak/`.** La règle `.gitignore` visant
  `keycloak/*.json` (des fichiers, pas le répertoire), une négation `!keycloak/…` aurait
  fonctionné — c'est la même mécanique que `!.vscode/launch.json`. Mais un répertoire dédié
  évite d'avoir à raisonner sur des règles qui se contredisent, et regroupe les ressources de
  l'environnement compose. Les deux realms de dev coexistent alors sans ambiguïté : celui de
  `keycloak/` sert au lancement VS Code, celui de `docker/` au compose
- ⚠️ **`spring-api-client` est délibérément absent.** La décision 4 prévoyait « trois
  clients ». Vérification faite, aucun n'était nécessaire : rien dans l'application ne le
  référence — seuls `KeycloakRealmRolesIT` (qui utilise le realm de **test**), le claim `azp`
  de `JwtForger` et la documentation le mentionnent. Un resource server ne s'authentifie
  jamais comme client, et le password grant qui était son unique consommateur a disparu du
  projet le 2026-08-25. Le transporter ici aurait été du culte du cargo
  → ⚠️ **divergence assumée à signaler** : `CLAUDE.md` et `docs/token-keycloak.html`
     décrivent un realm de dev à trois clients. C'est toujours vrai du realm de `keycloak/`,
     faux de celui-ci. À mentionner à la clôture du chantier
  → conséquence heureuse : le realm est sans secret **par construction** et non par
     précaution. Il n'y a aucun `client_secret` à omettre, puisqu'aucun client confidentiel

**Import réel vérifié**, dans un conteneur Keycloak jetable (port 8085, pour ne pas
perturber celui du poste sur 8081) — et non par simple validation JSON :

| Contrôle | Attendu | Obtenu |
|----------|---------|--------|
| Import sans champ rejeté | aucun `Unrecognized field` | ✅ |
| `ADMIN` composite | inclut `USER` | ✅ |
| Rôles des utilisateurs | andriy → ADMIN, marie → USER | ✅ |
| Password grant sur `swagger-ui` | refusé | ✅ `unauthorized_client — Client not allowed for direct access grants` |
| Autorisation **sans** `code_challenge_method` | refusée | ✅ 302 d'erreur vers la redirect URI |
| Autorisation **avec** PKCE S256 | page de login | ✅ 200 |
| `redirect_uri` non déclarée | rejetée | ✅ 400 |

⚠️ Les trois derniers contrôles ne sont pas décoratifs : sans eux, un realm important
correctement mais laissant passer le password grant ou une autorisation sans PKCE serait
indiscernable d'un realm correct. C'est le même argument que les « verts discriminants » de
l'étape 2 du chantier Testcontainers.

→ le 302 du cinquième contrôle **confirme la rectification du 2026-08-25** consignée dans
   `CLAUDE.md` : ce n'est pas un succès mais une redirection d'**erreur** vers le callback
   (`error=invalid_request&error_description=Missing+parameter:+code_challenge_method`).
   Une fois la `redirect_uri` validée, OAuth2 renvoie les erreurs *vers elle* plutôt qu'en
   HTTP. Le 400 du dernier contrôle est ce à quoi ressemble un vrai rejet

⚠️ **Reste ouvert pour l'étape 4** : le mot de passe de la console d'admin. Le compose doit
poser `KC_BOOTSTRAP_ADMIN_PASSWORD`, et un `admin/admin` en clair dans un fichier versionné
annulerait le durcissement du 2026-08-25. Mais une valeur exigée de l'utilisateur casserait
le `clone && up`. À arbitrer — ce n'est pas le même compromis que pour les mots de passe des
deux utilisateurs de test, qui sont triviaux et assumés parce qu'ils ne donnent accès qu'à
un realm applicatif local.

### Étape 4 — réalisée le 2026-08-27

`src/main/resources/application-docker.yml` et `docker-compose.yml`. Pile démarrée, chaîne
complète vérifiée de bout en bout.

**La décision 6 est tranchée — et par la configuration seule, sans une ligne de Java.**

Le plan listait trois pistes en refusant d'en choisir une avant l'expérience. La retenue
n'était aucune des trois telle qu'écrite : c'est la troisième (« dissocier validation et
découverte »), mais obtenue **sans** `OAuth2TokenValidator` maison, parce que Spring Boot le
prévoit déjà. Renseigner **les deux** propriétés à la fois :

```yaml
issuer-uri:  http://localhost:8081/realms/demo-bank                              # ce qu'on EXIGE
jwk-set-uri: http://keycloak:8080/realms/demo-bank/protocol/openid-connect/certs # d'où on LIT
```

Quand `jwk-set-uri` est présent, Boot ne fait **aucune découverte OIDC** — il construit le
décodeur directement sur cette URL — et applique quand même le validateur d'issuer bâti
depuis `issuer-uri`. Les deux rôles que l'`issuer-uri` cumulait en profil `dev` (aller
chercher les clés / exiger un émetteur) se séparent proprement, ce qui est exactement ce
que la topologie réseau réclamait.

Côté Keycloak, `KC_HOSTNAME: http://localhost:8081` fige le claim `iss` : sans lui, Keycloak
le dérive de l'URL de chaque requête et les deux interlocuteurs verraient deux émetteurs
différents.

⚠️ **Effet de bord à connaître** : avec `jwk-set-uri`, le décodeur est construit sans appel
réseau au démarrage. L'application ne meurt donc **plus** au boot si Keycloak est absent —
elle échouera au premier token présenté. C'est un changement de comportement par rapport aux
profils `dev` et `prod`, pas une amélioration délibérée. Le `condition: service_healthy` sur
Keycloak reste dans le compose : on préfère un démarrage ordonné à un premier 401 inexpliqué.

Autres choix non anticipés :

- ⚠️ **`eclipse-temurin:21-jre` embarque curl et wget** — la réserve de la décision 7
  (« une image JRE nue ne contient ni curl ni wget ») est **fausse** pour cette image, qui
  est basée sur Ubuntu. Le healthcheck applicatif appelle donc simplement
  `curl -fsS http://localhost:8080/public/ping`, sans rien ajouter à l'image, et sans avoir
  eu à trancher la question de l'actuator
- ⚠️ **L'image Keycloak, elle, n'a ni curl, ni wget, ni nc** — mais elle a `bash`, dont la
  redirection `/dev/tcp` suffit à parler HTTP. Le healthcheck interroge `/health/ready` sur
  le port de management 9000 (activé par `KC_HEALTH_ENABLED`)
- **Postgres ne publie aucun port.** Seule l'application lui parle, par le réseau interne.
  Le conflit de ports redouté par la décision 8 se réduit donc au seul Keycloak, qui doit
  bien occuper 8081 puisque c'est l'URL que les tokens portent. Les deux environnements
  restent exclusifs, mais sur un seul point
- **Aucun volume sur Keycloak** : le realm est réimporté à chaque démarrage. C'est ce qui
  désamorce le piège `IGNORE_EXISTING` — avec un volume persistant, modifier le realm
  versionné n'aurait aucun effet, sans le moindre message
- **Le mot de passe d'admin est arbitré par le binding réseau, pas par sa valeur.** Les
  ports sont publiés sur `127.0.0.1` et non `0.0.0.0`, donc la console n'est joignable que
  depuis la machine. `admin` par défaut (surchargeable par `KC_ADMIN_PASSWORD`) devient alors
  acceptable pour la même raison que `andriy/password` : rien n'est exposé. Le durcissement
  du 2026-08-25 visait un conteneur de dev longue durée, lui publié sur toutes les interfaces

**Chaîne complète vérifiée**, contre les conteneurs du compose :

| Requête | Attendu | Obtenu |
|---------|---------|--------|
| `GET /public/ping` sans token | 200 | ✅ |
| `GET /api/profile` sans token | 401 | ✅ |
| `GET /api/profile` (andriy) | 200 | ✅ |
| `GET /api/books` (marie, USER) | 200 | ✅ |
| `DELETE /api/books/1` (marie) | 403 | ✅ |
| `DELETE /api/books/1` (andriy) | 404 | ✅ |
| `GET /api/profile`, token bidon | 401 | ✅ |
| `POST` puis `DELETE /api/books/{id}` (andriy) | 201 puis 204 | ✅ |

⚠️ Le token de vérification a été obtenu en activant le direct access grant **à chaud** par
l'API d'admin, puis remis à `false`. Le realm versionné reste PKCE-only : un flow PKCE ne se
scripte pas, c'est la même contrainte qui garde `KeycloakRealmRolesIT` sur le password grant.
L'absence de volume Keycloak fait de toute façon disparaître la modification au prochain `up`.

Ce que ce tableau prouve et qu'un simple « ça démarre » n'aurait pas prouvé : le token porte
`iss: http://localhost:8081/...` tandis que Spring lit les clés sur `keycloak:8080`, et la
validation passe quand même. Le couple **403 / 404** reste la preuve la plus parlante — marie
est arrêtée par l'`AuthorizationFilter`, andriy le franchit et atteint un contrôleur qui ne
trouve rien.

**Confirmation de la correction annoncée dans les prérequis** : le spec servi par
l'application conteneurisée est **identique octet pour octet** à `api/openapi.json` commité,
et son `openIdConnectUrl` vaut bien `http://localhost:8081/...` — l'adresse du navigateur.
`CLAUDE.md` se trompait donc en annonçant une régénération nécessaire, et la raison de fond
est confirmée : cette URL s'adresse au navigateur, qui joint Keycloak par l'hôte quoi qu'il
arrive.

### Étape 5 — réalisée le 2026-08-27

La seule étape qui teste la thèse d'ouverture du chantier, et donc la seule dont l'échec
aurait invalidé tout le reste.

Protocole : `git clone` de la branche dans un répertoire hors du projet, puis **rien d'autre
que `docker compose up -d --build`**. Aucun fichier créé, aucune variable posée, aucun secret
obtenu.

**Ce que le clone ne contient pas**, vérifié avant de démarrer — c'est la prémisse du
chantier, elle méritait d'être constatée plutôt que supposée :

| Fichier | Dans le clone |
|---------|---------------|
| `.env` | absent |
| `keycloak/demo-bank-realm.json` | absent |
| `keycloak/dev-credentials.txt` | absent |
| `postman/Local Dev.postman_environment.json` | absent |

**Résultat** :

| Requête | Attendu | Obtenu |
|---------|---------|--------|
| `GET /public/ping` sans token | 200 | ✅ |
| `GET /api/profile` sans token | 401 | ✅ |
| `GET /api/profile` (andriy) | 200 | ✅ |
| `GET /api/books` (marie, USER) | 200 | ✅ |
| `DELETE /api/books/1` (marie) | 403 | ✅ |
| `DELETE /api/books/1` (andriy) | 404 | ✅ |
| `GET /swagger-ui/index.html` | 200 | ✅ |

`iss` du token : `http://localhost:8081/realms/demo-bank`, rôles `[ADMIN, USER]`.

→ **la procédure manuelle en 5 étapes de « Reconstruire l'environnement de dev » n'est plus
   la seule voie d'entrée dans le projet.** Elle reste nécessaire pour le mode de travail
   VS Code, qui suppose les conteneurs du poste ; elle n'est plus un prérequis pour *voir le
   projet fonctionner*

Incidents rencontrés, tous deux extérieurs au compose :

- ⚠️ **Le bind-mount du realm est refusé depuis `/tmp`** : `mounts denied: the path … is not
  shared from the host`. C'est le partage de fichiers du démon Docker, pas un défaut du
  compose — le même `up` depuis un répertoire sous `$HOME` fonctionne. À savoir si le projet
  est un jour cloné dans un chemin exotique
- ⚠️ **Le clone impose un commit** : un dépôt ne clone que ce qui est commité. Le chantier a
  donc été commité sur `feat/docker` (deux commits, non poussés) avant de pouvoir être
  validé. Ordre inhabituel — ici la vérification vient après le commit et non avant

⚠️ Le test a de nouveau réclamé d'activer le direct access grant à chaud pour obtenir un
token sans navigateur, puis de le remettre à `false`. Ce qui n'est donc **pas** couvert par
cette étape : le flow PKCE réel dans un navigateur depuis le compose. Il l'a été le
2026-08-25 contre l'environnement de dev, et rien dans la dockerisation ne touche au client
`swagger-ui` ni à sa redirect URI — mais ce n'est pas la même chose que de l'avoir vu.

## Décisions et rationnel

### 1. Dockerfile écrit à la main, pas de buildpacks

- ❌ **`mvn spring-boot:build-image`** (Cloud Native Buildpacks) — c'est pourtant l'option
  recommandée par défaut par Spring, et objectivement souvent meilleure : couches optimisées,
  JVM calibrée sur les limites mémoire du conteneur, image reconstructible sans rebuild
  applicatif pour un patch de sécurité de l'OS. Écartée pour deux raisons : c'est une boîte
  noire dont on n'apprend rien, et elle télécharge un builder de plusieurs centaines de Mo
  au premier appel. Sur un projet dont l'objet est de comprendre les mécanismes, un fichier
  lisible de 25 lignes vaut mieux qu'un goal Maven qui fait tout.
- ❌ **Jib** (plugin Google) — construit sans démon Docker, mais ajoute une dépendance de
  build et sa propre logique de couches. Même reproche.
- ✅ **`Dockerfile` multi-stage**, lisible, versionné.

⚠️ À réévaluer le jour du déploiement Azure : la calibration mémoire automatique des
buildpacks est un vrai bénéfice sur un conteneur contraint, et l'argument pédagogique aura
été consommé par ce chantier.

### 2. Multi-stage + extraction du jar en couches

- ❌ **`COPY target/*.jar`** — exige un `mvn package` préalable, donc une image qui dépend de
  l'état du disque du développeur au lieu du contenu du dépôt. C'est aussi ce qui rendrait le
  futur job *deploy* dépendant d'un ordre d'étapes implicite.
- ❌ **Une image unique `FROM maven:...`** — embarque Maven, le JDK complet et le cache `.m2`
  dans l'image livrée, pour un besoin d'exécution qui se limite à un JRE.
- ✅ **Deux étages** : le premier compile (JDK + Maven), le second part d'un JRE nu et ne
  copie que le résultat.

L'ordre des instructions du premier étage n'est pas cosmétique : `COPY pom.xml` puis
résolution des dépendances **avant** `COPY src`. Chaque instruction crée une couche réutilisée
tant que ses entrées sont identiques ; copier les sources en premier ferait re-télécharger
tout Maven à chaque modification d'une ligne de code.

Même logique appliquée au jar lui-même. Le fat jar fait **61 Mo**, dont l'essentiel est des
dépendances qui ne bougent jamais et ~2 Mo de classes applicatives qui changent à chaque
commit. En une seule couche, chaque rebuild invalide les 61 Mo.

⚠️ **La commande a changé et la documentation en circulation est périmée** :
`-Djarmode=layertools` (Boot ≤ 3.2) n'existe plus. Vérifié le 2026-08-27 sur le jar réel du
projet, Boot 4.1 n'expose que `-Djarmode=tools` avec les sous-commandes `extract`,
`list-layers` et `help`. Les quatre couches sont disponibles sans configuration :
`dependencies`, `spring-boot-loader`, `snapshot-dependencies`, `application`.

### 3. `.dockerignore` — une mesure de sécurité, pas d'optimisation

Sans lui, `docker build .` envoie **tout le répertoire** au démon Docker comme contexte. Dans
ce projet précisément, cela inclut les trois fichiers qui sont gitignorés pour la seule
raison qu'ils portent des secrets :

| Fichier | Contenu |
|---------|---------|
| `.env` | `DB_PASSWORD` |
| `keycloak/dev-credentials.txt` | mot de passe admin, les deux utilisateurs, le client_secret |
| `keycloak/demo-bank-realm.json` | le `client_secret` en clair |

⚠️ Le risque n'est pas théorique et il est **irréversible** : une couche d'image se
`docker save`, se pousse sur un registre, et **reste lisible même si une instruction
ultérieure supprime le fichier**. Un `COPY . .` maladroit suffirait. Le `.dockerignore` est
l'équivalent Docker du `.gitignore` et il est écrit **en premier**, avant le moindre
`docker build` — d'où sa place en étape 1 du séquencement.

Bénéfice annexe, secondaire : `target/` ne part plus dans le contexte.

### 4. Realm de dev versionné, sans aucun secret — tous les clients publics

C'est la décision qui débloque le `clone && up`, et le prolongement direct de la décision 3
de `plan-testcontainers.md` (« realm de test versionné dans `src/test/resources` »), appliqué
cette fois au realm de **développement**.

- ❌ **Monter `keycloak/demo-bank-realm.json`** depuis le compose — il est gitignoré, donc
  absent d'un clone neuf. Le compose échouerait chez tout le monde sauf sur ce poste :
  exactement le problème que le chantier veut supprimer.
- ❌ **Inventer un faux `client_secret`** pour pouvoir versionner le realm — un secret
  factice dans un fichier versionné ressemble à un vrai secret, et la convention du projet
  (« pas de secrets dans le code ou fichiers versionnés ») cesserait d'être lisible au
  premier coup d'œil.
- ✅ **Un realm dont tous les clients sont `publicClient: true`**, donc sans un seul secret
  à porter.

Ce que rend possible cette option, et qui n'avait pas été formulé jusqu'ici :
**l'application n'utilise jamais de `client_secret`**. Vérifié le 2026-08-27 — aucun des
trois `application*.yml` ne déclare de `client-secret`, seulement un `issuer-uri`. C'est
normal et structurel : un *resource server* ne fait que **valider** des tokens, il n'en
demande jamais. Le client confidentiel `spring-api-client` n'a jamais servi qu'au password
grant, qui ne subsiste plus que dans `KeycloakRealmRolesIT` — sur un realm de test où il est
déjà public.

⚠️ Le realm de test **n'est pas réutilisable tel quel** : il ne déclare qu'un seul client
(`spring-api-client`), là où le realm de dev en a besoin de trois — plus `swagger-ui` et
`postman`, tous deux déjà publics. Il fournit en revanche le socle exact (rôles USER/ADMIN,
composite, les deux utilisateurs) en 75 lignes.

⚠️ Piège connu, hérité de l'étape 3 du chantier Testcontainers : **aucun commentaire n'est
possible dans ce JSON**, l'import Keycloak rejetant tout champ inconnu, `_comment` compris.
La documentation du fichier vit donc ailleurs — ici.

⚠️ Piège d'exploitation, déjà consigné dans `CLAUDE.md` : l'import est en
`IGNORE_EXISTING`. Modifier le realm versionné et relancer le compose **ne change rien** si
le volume Keycloak porte déjà le realm. Il faut un `docker compose down -v`.

### 5. Un profil `docker`, et surtout aucune modification de `dev`

Décision déjà actée dans `CLAUDE.md`, reprise ici pour sa raison : `application-dev.yml`
décrit le poste de développement avec ses conteneurs sur `localhost:5433` et `localhost:8081`.
C'est une configuration qui reste valable et utilisée — lancer l'application depuis VS Code
avec la base et Keycloak en conteneurs, sans dockeriser l'application elle-même, restera le
mode de travail normal pour développer.

Un quatrième fichier `application-docker.yml` s'ajoute donc à côté de `dev` et `prod`, activé
par `SPRING_PROFILES_ACTIVE=docker` dans le compose.

⚠️ **Les tests ne sont pas concernés** et ne doivent pas l'être : aucun n'utilise
`@ActiveProfiles`, ils tournent donc en `dev`, et chacun surcharge ce qui le concerne par
`@DynamicPropertySource` ou `@ServiceConnection`. C'est ce qui avait permis au découpage
dev/prod du 2026-08-25 de ne rien casser, et la même propriété protège celui-ci.

### 6. Le claim `iss` — le seul vrai piège du chantier

L'`issuer-uri` a **deux consommateurs qui ne sont pas au même endroit du réseau** :

| Qui | Joint Keycloak par |
|-----|--------------------|
| Spring, depuis son conteneur | `http://keycloak:8080/...` (nom de service du réseau compose) |
| Le navigateur (Swagger UI, Postman) | `http://localhost:8081/...` (port publié sur l'hôte) |

Or **Keycloak dérive le claim `iss` de l'URL par laquelle on l'appelle** — constaté à
l'étape 3 du chantier Testcontainers, où l'absence de `KC_HOSTNAME` était précisément
exploitée pour que l'issuer attendu et l'URL du token endpoint soient produits par la même
méthode.

Ici cette propriété se retourne contre nous. Le navigateur obtiendrait un token portant
`iss: http://localhost:8081/realms/demo-bank`, Spring attendrait
`http://keycloak:8080/realms/demo-bank`, et **toutes les requêtes tomberaient en 401** alors
que chaque fichier de configuration, lu isolément, paraît correct.

Pistes à départager **expérimentalement**, pas sur le papier :

1. **`KC_HOSTNAME` fixé + une seule URL joignable des deux côtés** — l'entrée `keycloak`
   ajoutée au `/etc/hosts` du poste. Simple côté configuration, mais impose une manipulation
   manuelle hors du dépôt : ce serait une sixième étape de reconstruction, donc un recul par
   rapport à l'objectif du chantier.
2. **`extra_hosts: host.docker.internal` côté Spring**, Keycloak publié sur `localhost:8081`
   et `KC_HOSTNAME` aligné dessus — les deux parties utilisent alors la même URL littérale.
3. **Dissocier validation et découverte** — `jwk-set-uri` sur l'adresse réseau interne, et
   l'issuer attendu validé séparément. Techniquement propre, mais ajoute du code Java à
   `SecurityConfig` pour un problème d'infrastructure : à n'envisager que si 1 et 2 échouent.

⚠️ Aucune de ces options n'est retenue à l'ouverture du chantier. Trancher ici, avant
d'avoir vu le comportement réel, reproduirait l'erreur de la décision 5 de
`plan-testcontainers.md` — une affirmation de plan (« il *faut* du vrai HTTP ») que
l'écriture du test a démentie.

### 7. Ordre de démarrage : `depends_on` ne suffit pas

⚠️ **L'application meurt au démarrage si Keycloak n'est pas joignable.** Ce n'est pas une
dégradation tardive : le `NimbusJwtDecoder` va chercher `.well-known/openid-configuration`
au chargement du contexte. Une base absente se voit plus tard, un Keycloak absent tue le boot
— déjà consigné dans `CLAUDE.md`, et `OpenApiContractIT` le contourne explicitement en
démarrant un faux endpoint OIDC plutôt qu'un vrai Keycloak.

Or Keycloak met **~20 s** à répondre. Un `depends_on` simple n'attend que la *création* du
conteneur, pas sa disponibilité : le compose démarrerait l'application dans la seconde et
elle échouerait. Il faut donc `condition: service_healthy`, donc un *healthcheck* sur
Keycloak.

Question ouverte pour l'application elle-même, qui n'a pas de healthcheck naturel :
**le projet n'a pas d'actuator** (vérifié le 2026-08-27, absent du pom).

- ❌ **Ajouter `spring-boot-starter-actuator`** pour ce seul besoin — élargit la surface
  exposée (`/actuator/**` devrait être arbitré dans `SecurityConfig`, où rien ne le couvre
  aujourd'hui) pour un besoin d'orchestration. Décision qui mérite son propre chantier, pas
  d'être prise en passant.
- ✅ **`/public/ping`**, qui existe déjà et est en `permitAll`. Suffisant pour un healthcheck.

⚠️ Réserve technique à vérifier : une image JRE nue ne contient **ni `curl` ni `wget`**. Le
healthcheck devra donc soit s'en passer, soit ajouter le binaire à l'image — un ajout qu'il
faudra justifier plutôt que subir.

### 8. Postgres et Keycloak : mêmes images, conteneurs distincts des conteneurs de dev

Reprise de la décision 6 de `plan-testcontainers.md`, pour la même raison et avec le même
piège : les conteneurs `postgres-local` (port 5433) et `keycloak` (port 8081) du poste ne
doivent **pas** être réutilisés par le compose.

⚠️ Conflit de ports garanti si le compose publie 5433 et 8081 pendant que les conteneurs de
dev tournent. À trancher à l'étape 4 : publier sur d'autres ports hôte, ou assumer que les
deux environnements sont exclusifs.

⚠️ Et surtout, conséquence directe de la décision 6 : la valeur de `KC_HOSTNAME` dépend du
port publié. Changer le port hôte de Keycloak change le claim `iss`. Les deux questions
ne sont pas indépendantes.

## Prérequis techniques identifiés

Tout ce qui suit a été **vérifié le 2026-08-27** contre le projet réel, pas supposé.

- ✅ **`-Djarmode=tools` est le bon mode en Boot 4.1** — `layertools` a disparu. Les quatre
  couches (`dependencies`, `spring-boot-loader`, `snapshot-dependencies`, `application`) sont
  listées sans configuration dans le pom
- ✅ **`spring-boot-devtools` n'est pas un problème** — il est en `<scope>runtime</scope>`,
  ce qui laissait craindre sa présence dans l'image, mais le repackaging du
  `spring-boot-maven-plugin` l'exclut du jar. Vérifié : `unzip -l` sur le jar ne le trouve
  pas. Aucune exclusion à écrire
- ✅ **Le jar fait 61 Mo** — c'est la mesure qui justifie le découpage en couches, pas une
  estimation
- ⚠️ **Pas d'actuator dans le pom** → voir décision 7
- ⚠️ **Aucun `client-secret` dans les trois `application*.yml`** → voir décision 4
- ⚠️ **`OpenApiContractIT` n'est pas menacé par ce chantier — et `CLAUDE.md` se trompe sur
  ce point.** Le travail restant n° 3 annonce que « l'URL figée dans `api/openapi.json` devra
  être régénérée ». C'est **faux** : le test épingle lui-même
  `app.openapi.oidc-issuer-uri` à `http://localhost:8081/realms/demo-bank` via
  `@DynamicPropertySource`, précisément pour que le spec ne dépende pas de l'environnement.
  Ajouter un profil `docker` ne peut donc pas faire diverger le fichier commité
  → et c'est cohérent au-delà du test : l'URL du spec s'adresse au **navigateur** du
     développeur, qui joint Keycloak par l'hôte. `localhost:8081` y reste la bonne valeur
     même quand l'application, elle, passe par le réseau interne
  → ⚠️ à corriger dans `CLAUDE.md` à la clôture du chantier
- Docker Compose V2 (`docker compose`, pas `docker-compose`) — c'est la forme installée et
  la seule maintenue

## État au moment de l'ouverture du chantier

- Branche `feat/docker`, ouverte depuis `develop` le 2026-08-27
- **Aucun** `Dockerfile`, `docker-compose.yml` ni `.dockerignore` dans le dépôt
- **Aucun `README.md`** — un visiteur du dépôt GitHub tombe sur `CLAUDE.md`, un fichier
  adressé à un assistant. Hors périmètre de ce chantier, mais c'est le corollaire immédiat :
  rendre le projet exécutable sans dire nulle part comment l'exécuter n'aurait guère de sens
- Java 21, Spring Boot 4.1.0, `springsecurity-0.0.1-SNAPSHOT.jar` (61 Mo)
- Conteneurs de dev en place : `postgres-local` (postgres:17, port 5433) et `keycloak`
  (quay.io/keycloak/keycloak:26.6.4, port 8081)
- 42 tests unitaires + 24 IT, couverture instructions 98,4 %
- ⚠️ Deux branches de documentation non fusionnées au moment de l'ouverture :
  `docs/origine-page-login` (1 commit) et `develop` (2 commits d'avance sur `master`,
  non poussés). Sans rapport avec ce chantier, mais à ne pas perdre de vue
