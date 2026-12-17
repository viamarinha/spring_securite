# Démo AWS — journal de chantier

> Sorti de CLAUDE.md le 2026-12-15. Journal du chantier `feat/demo-aws` : décisions,
> vérifications, pièges. L'état courant (ce qui reste à faire) est dans CLAUDE.md.

☁️ **Décision (2026-12-14) : AWS au lieu d'Azure.** Les employeurs visés (assurance au
Québec : Intact, Beneva) sont sur AWS. La bascule ne touche **aucune ligne de code** : le
projet n'utilisait encore aucun service Azure, tout est conteneurisé et configuré par
l'environnement. Seuls changent les phases 2 (déploiement), 3 (Bedrock au lieu d'Azure
OpenAI) et 4 (CloudWatch au lieu d'Azure Monitor). pgvector reste : la décision du
2026-09-14 était déjà indépendante du cloud. Les mentions d'Azure plus bas dans ce fichier
sont **historiques** (raisons d'un choix passé) et restent telles quelles.

🚀 **Démo AWS — branche `feat/demo-aws`, ouverte le 2026-12-14.** Objectif : un lien à
envoyer au recruteur. Architecture la moins chère, ~20 $/mois payés par les 120 $ de crédits :
- **EC2 t3.small** (2 vCPU, 2 Go + 2 Go de swap) en **`us-east-1`** (Virginie du Nord),
  disque EBS 20 Go, **Elastic IP** pour une URL stable
  → ⚠️ `ca-central-1` (Montréal) était prévue, mais le **plan gratuit** du compte ne permet
     pas de la sélectionner (constaté le 2026-12-14). Sans effet pour une démo aux données
     fictives ; un vrai déploiement avec des données québécoises (Loi 25) l'exigerait
- **le compte n'est pas un compte classique** : « New Project » est un compte membre d'une
  organisation gérée par AWS, où l'on entre par le rôle `AccountFullAccessRole` depuis l'ID de
  créateur AWS (MFA déjà actif). Donc **pas** d'utilisateur IAM à créer, ni de MFA root à
  poser. Une limite de dépenses est déjà appliquée (`AWSServiceRoleForBudgetsSpendLimitMember`).
  Crédits : 120 $, 180 jours au 2026-12-14
- le **même compose**, plus une surcharge `docker-compose.aws.yml` et un service **Caddy**
  (HTTPS Let's Encrypt automatique) ; noms `api.<IP>.sslip.io` / `auth.<IP>.sslip.io`
- security group : 80/443 publics, 22 restreint à une IP (ou SSM Session Manager)
- ⚠️ **le HTTPS est obligatoire** et non cosmétique : sans contexte sécurisé, le navigateur
  n'expose pas `crypto.subtle` et le PKCE de Swagger UI échoue
- écartés pour une démo : RDS, ALB, NAT Gateway, EKS (15 à 75 $/mois chacun) ; ECS Fargate
  + RDS reste la cible « entreprise » possible plus tard, avec la même image
- compte : **AWS Budgets** avec alerte à 10 $ (MFA et accès déjà couverts, voir plus haut)

Ce qui doit quitter `localhost` (état au 2026-12-14) :
1. ✅ `KC_HOSTNAME` → URL publique de Keycloak, plus `KC_PROXY_HEADERS: xforwarded`, dans
   `docker-compose.aws.yml` (surcharge). `PUBLIC_DOMAIN` vient du `.env` du serveur, et `:?`
   fait échouer le démarrage s'il manque — vérifié par `docker compose config`
2. ✅ `issuer-uri` → `https://auth.${PUBLIC_DOMAIN}/realms/demo-bank`, par la variable
   `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUERURI` dans `docker-compose.aws.yml`.
   **Aucune modification** d'`application-docker.yml` ni du Java : la variable d'environnement
   l'emporte sur le YAML. `jwk-set-uri` reste `keycloak:8080` (même dissociation que pour le
   piège de l'`iss`)
   → vérifié le 2026-12-14 sur la pile complète, avec un faux domaine : l'app voit la
      variable, Keycloak annonce le même `issuer`, le JWKS interne répond 200, et les URL
      `/auth` et `/token` du spec OpenAPI **suivent seules** (`app.openapi.oidc-issuer-uri`
      se réfère à la propriété surchargée)
   → ✅ **prouvé avec de vrais tokens** (point 5) : un login PKCE simulé produit des tokens
      `iss = https://auth.<domaine>/…`, que Spring accepte
3. ✅ `servers` d'`OpenApiConfig` configurable : `app.openapi.server-url` et
   `server-description`, **`localhost:8080` / « Développement local » par défaut** dans
   `application.yml`, surchargés par `APP_OPENAPI_SERVERURL` / `APP_OPENAPI_SERVERDESCRIPTION`
   dans `docker-compose.aws.yml` — sinon *Execute* dans Swagger appelle le poste du visiteur
   → vérifié le 2026-12-14 : `OpenApiContractIT` vert (3/3) **sans régénérer**
      `api/openapi.json` ; pile AWS → `https://api.<domaine>` « Démo AWS », pile locale →
      `http://localhost:8080` « Développement local »
4. ✅ `redirectUris` / `webOrigins` de `swagger-ui` sur l'URL publique — **pas de variante
   du realm** : `docker/keycloak/demo-bank-realm.json` porte `${SWAGGER_UI_ORIGIN:http://localhost:8080}`,
   que **Keycloak** substitue à l'import (variable d'environnement, défaut après `:`).
   `docker-compose.aws.yml` pose `SWAGGER_UI_ORIGIN` sur le service keycloak. Un seul fichier
   pour les deux environnements : deux copies divergeraient
   → vérifié le 2026-12-14 dans les deux sens. Local : localhost → 200 + CORS, URL publique →
      400. AWS : localhost → 400, URL publique → 200 + CORS. Le 400 prouve que la valeur
      par défaut est bien **remplacée**, et non ajoutée
   → ⚠️ c'est Keycloak qui substitue, pas compose : compose n'interpole jamais le contenu
      d'un fichier monté. Le realm n'est versionné qu'avec la syntaxe Keycloak `${VAR:défaut}`
   → aucun test n'utilise ce realm (`KeycloakRealmRolesIT` a le sien, sous `src/test`)
5. ✅ comptes : mots de passe en `${ANDRIY_PASSWORD:password}`, `${MARIE_PASSWORD:password}`,
   `${RECRUTEUR_PASSWORD:password}` dans le realm (même substitution Keycloak qu'au point 4),
   et nouveau compte **`recruteur`** en USER seul — celui que l'on communique. En local, rien
   ne change (`password` partout). `docker-compose.aws.yml` les rend **obligatoires** (`:?`) :
   oublier l'un fait échouer le démarrage plutôt que de publier un ADMIN en `password`
   → vérifié le 2026-12-14 par un login authorization_code + PKCE **simulé** (page Keycloak,
      formulaire, échange du code avec le `code_verifier`), mode local et mode AWS :
      | Mode AWS (mots de passe de test) | Résultat |
      |---|---|
      | andriy / marie / recruteur, bon mot de passe | token, rôles `[ADMIN, USER]` / `[USER]` / `[USER]` |
      | les trois avec `password` | refusé |
      | `GET /api/books` sans token · recruteur | 401 · 200 |
      | `POST /api/books` recruteur | 201 |
      | `DELETE /api/books/999999` recruteur · andriy | **403 · 404** |
   → le couple 403 / 404 du 2026-08-25 se rejoue donc à l'identique avec l'émetteur public
   → ⚠️ ce test a laissé un livre « Test AWS » dans le volume `postgres-data` du compose local
6. ✅ console admin Keycloak : `KC_ADMIN_PASSWORD` **obligatoire** dans la surcharge **et**
   `/admin` (console + API d'admin) fermé en 403 par Caddy. Pour administrer : tunnel SSH
   vers `127.0.0.1:8081`, que le compose de base ne publie qu'en local
   → **Caddy 2.11** ajouté à `docker-compose.aws.yml`, configuration dans
      `docker/caddy/Caddyfile` : `api.<domaine>` → `app:8080` (la racine redirige vers
      Swagger UI), `auth.<domaine>` → `keycloak:8080`. Seul service publié sur `0.0.0.0`
      (80 et 443) ; volume `caddy-data` **indispensable** (certificats, sinon limite Let's
      Encrypt de 5 certificats identiques par semaine)
   → ✅ **toute la chaîne HTTPS testée en local** le 2026-12-14 avec `PUBLIC_DOMAIN=localhost` :
      pour les noms `*.localhost`, Caddy émet ses propres certificats (CA interne), sans
      Let's Encrypt. Résultats : HTTP → 308 HTTPS ; `/` → 302 Swagger UI ; `issuer` et
      `action` du formulaire de login en `https://auth.localhost` (donc `X-Forwarded-*` bien
      pris en compte) ; `/admin/` et `/admin/realms/…` → 403 ; recruteur via Caddy → GET 200,
      DELETE 403 ; `admin/admin` refusé, le mot de passe fourni accepté
   → seul point non testable en local : l'obtention du certificat **Let's Encrypt**, qui
      exige un nom public et le port 80 ouvert — à constater sur EC2
   → `.env` du serveur : `PUBLIC_DOMAIN`, `ANDRIY_PASSWORD`, `MARIE_PASSWORD`,
      `RECRUTEUR_PASSWORD`, `KC_ADMIN_PASSWORD`, plus `DB_USERNAME` / `DB_PASSWORD`
7. ✅ dépôt GitHub **public** — vérifié le 2026-12-14 (`gh repo view` → `PUBLIC`, page accessible sans connexion)

