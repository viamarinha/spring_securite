# Docker & compose — décisions et pièges

> Chargé automatiquement quand on travaille sous `docker/` (realm, Caddyfile). ⚠️ Le
> `Dockerfile` et les `docker-compose*.yml` sont à la racine : avant de les modifier, lire
> ce fichier. Sorti de CLAUDE.md le 2026-12-15 ; il fait foi pour son sujet. Journal de la
> démo AWS : `docs/plan-aws.md`.

## Docker & compose (2026-08-27)
- `docker compose up -d --build` monte **PostgreSQL + Keycloak + l'application**. Depuis un
  clone neuf, sans rien créer : validé le 2026-08-27 dans un répertoire temporaire
- ⚠️ **EXCLUSIF avec les conteneurs de dev du poste** : Keycloak doit occuper 8081 ici aussi,
  puisque c'est l'URL que les tokens porteront. `docker stop keycloak` avant. PostgreSQL ne
  publie **aucun** port dans le compose, donc aucun conflit avec `postgres-local` sur 5433

### Le piège de l'`iss`, et sa solution
⚠️ **C'est le seul point réellement difficile de la dockerisation.** L'issuer a deux
consommateurs qui ne sont pas au même endroit du réseau :

| Qui | Joint Keycloak par |
|-----|--------------------|
| Le navigateur (Swagger UI, Postman) | `http://localhost:8081/…` — port publié sur l'hôte |
| Spring, depuis son conteneur | `http://keycloak:8080/…` — nom de service |

Keycloak dérivant le claim `iss` de l'URL appelée, un token pris par le navigateur porte
`localhost:8081` alors que Spring attendrait `keycloak:8080` → **401 sur tout**, avec une
configuration qui paraît correcte fichier par fichier.

Solution, **par la configuration seule, sans une ligne de Java** :
```yaml
issuer-uri:  http://localhost:8081/realms/demo-bank                              # ce qu'on EXIGE
jwk-set-uri: http://keycloak:8080/realms/demo-bank/protocol/openid-connect/certs # d'où on LIT
```
→ quand `jwk-set-uri` est présent, Boot ne fait **aucune découverte OIDC** et applique quand
   même le validateur d'issuer bâti depuis `issuer-uri`. Les deux rôles que l'`issuer-uri`
   cumule en profil `dev` se séparent
→ côté Keycloak, `KC_HOSTNAME: http://localhost:8081` **fige** le claim `iss`
→ ⚠️ **effet de bord** : le décodeur se construit sans appel réseau, donc l'application ne
   meurt **plus** au démarrage si Keycloak est absent (contrairement aux profils `dev` et
   `prod`) — elle échoue au premier token. Le `condition: service_healthy` reste dans le
   compose : mieux vaut un démarrage ordonné qu'un 401 inexpliqué

### Le realm du compose
- `docker/keycloak/demo-bank-realm.json` — **versionné et sans aucun secret**
- ⚠️ **Deux clients seulement** (`swagger-ui`, `postman`), là où le realm de dev en a trois :
  `spring-api-client` est **délibérément absent**. Un resource server ne s'authentifie jamais
  comme client, et le password grant — son unique consommateur — a quitté le projet le
  2026-08-25. Le realm est donc sans secret **par construction**
  → ⚠️ divergence assumée : `docs/token-keycloak.html` décrit le realm à trois clients. C'est
     vrai de `keycloak/demo-bank-realm.json` (dev), faux de celui du compose
- ⚠️ **Aucun volume sur Keycloak** : le realm est réimporté à chaque démarrage. C'est ce qui
  désamorce le piège `IGNORE_EXISTING` — avec un volume, modifier le realm versionné n'aurait
  aucun effet, sans le moindre message

### L'image
- `Dockerfile` multi-stage JDK → JRE. **164 Mo** (`docker image inspect`)
- ⚠️ **`docker image ls` affiche 575 Mo et ment** : BuildKit produit des manifestes
  d'attestation et `ls` additionne tout. Se fier à `inspect`
- Jar éclaté en 4 couches : **63,2 Mo de dépendances contre 221 Ko d'application**. Un commit
  n'invalide que la dernière
- ⚠️ **`-Djarmode=tools` et non `-Djarmode=layertools`** : ce dernier a disparu après Boot 3.2
  et reste partout dans la documentation en circulation
- ⚠️ L'ENTRYPOINT n'est **pas** `java -jar` : l'extraction produit un jar **éclaté**. C'est
  `org.springframework.boot.loader.launch.JarLauncher` — le segment `.launch` date de Boot 3.2
- ⚠️ `.dockerignore` en **liste blanche** (`*` puis réintroduction). Une liste noire ne
  protège que ce qu'on a pensé à nommer ; ici le contexte de build côtoie `.env`,
  `dev-credentials.txt` et le realm de dev. Une couche d'image reste lisible même si une
  instruction ultérieure supprime le fichier
- ⚠️ **`mvnw` était enregistré en mode 100644**, sans bit exécutable — corrigé le 2026-08-27.
  `./mvnw` échouait en `exit 126` sur tout clone Linux, et rien ne l'avait détecté : la CI
  appelle `mvn` et non `./mvnw`
- Healthchecks : `eclipse-temurin:21-jre` **a** curl (base Ubuntu) → `/public/ping`. L'image
  Keycloak n'a ni curl ni wget ni nc, mais elle a bash → redirection `/dev/tcp` sur
  `/health/ready` (port 9000, `KC_HEALTH_ENABLED`)
- Mot de passe d'admin : **arbitré par le binding réseau, pas par sa valeur**. Les ports sont
  publiés sur `127.0.0.1` et non `0.0.0.0`, donc `admin` par défaut (surchargeable par
  `KC_ADMIN_PASSWORD`) est acceptable pour la même raison qu'`andriy/password`. Le durcissement
  du 2026-08-25 visait le conteneur de dev longue durée, lui exposé sur toutes les interfaces
- ⚠️ **Le bind-mount du realm est refusé depuis `/tmp`** (`mounts denied: … not shared from
  the host`) : c'est le partage de fichiers du démon, pas un défaut du compose. Cloner sous
  `$HOME`

