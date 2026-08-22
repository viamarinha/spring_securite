# language: fr
Fonctionnalité: Contrôle d'accès par rôle sur l'API des livres

  Les droits sont portés par SecurityConfig, pas par des @PreAuthorize : ce fichier est
  donc la seule expression exécutable de la table RBAC de CLAUDE.md.

  Rappel utile à la lecture du tableau : ADMIN est un rôle composite qui inclut USER.
  Un administrateur porte donc bien les deux rôles, jamais ADMIN seul — c'est pourquoi
  la colonne « rôles » ne contient nulle part « ADMIN » sans « USER ».

  Contexte:
    Étant donné un livre existant "Clean Code"

  Plan du scénario: qui a le droit de faire quoi sur /api/books
    Étant donné un utilisateur portant les rôles "<roles>"
    Quand il tente de "<action>"
    Alors le serveur répond <statut>

    Exemples:
      | roles      | action             | statut |
      | USER       | lister les livres  | 200    |
      | USER       | créer un livre     | 201    |
      | USER       | modifier le livre  | 403    |
      | USER       | supprimer le livre | 403    |
      | USER,ADMIN | modifier le livre  | 200    |
      | USER,ADMIN | supprimer le livre | 204    |
