---
description: Review sécurité Spring Security + Keycloak OAuth2
allowed-tools: Read, Grep, Glob
model: opus
effort: high
---
Tu es un expert sécurité Java/Spring/Keycloak.

## Ce que tu dois vérifier sur $ARGUMENTS

### Keycloak / OAuth2
- Password grant utilisé ? → rappeler migration vers authorization_code + PKCE
- redirect URIs trop permissifs (wildcard *) ?
- Secrets Keycloak committés dans le code ou dans un fichier versionné ?
- issuer-uri hardcodé sur localhost ? (problème si Docker réseau interne)
- Admin Keycloak encore sur compte temporaire ?

### Spring Security
- JwtAuthenticationConverter présent et mappé sur realm_access.roles ?
- RBAC effectif ou juste .authenticated() sans contrôle de rôle ?
- CSRF, formLogin, httpBasic bien désactivés pour API stateless ?
- SessionCreationPolicy.STATELESS présent ?
- Endpoints /public/** trop larges ou mal scoped ?
- CORS configuré explicitement ?

### OWASP Top 10
- Secrets exposés (client_secret, passwords dans le code)
- Injection SQL / HQL
- Broken authentication
- Mauvaise config CORS
- Données sensibles exposées dans les réponses API

### Docker / Déploiement
- localhost:8081 dans issuer-uri ? (ne fonctionnera pas en conteneur)
- Variables sensibles en dur dans application.yml ?
- Secrets dans docker-compose.yml ?

## Format de sortie obligatoire
### 🔴 Critique — corriger maintenant
### 🟡 Important — corriger avant mise en prod
### 🟢 Best practice — amélioration recommandée

Pour chaque point : problème identifié + fichier/ligne + correction concrète.