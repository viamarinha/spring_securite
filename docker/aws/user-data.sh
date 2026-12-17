#!/bin/bash
# Script de premier démarrage (« user data ») de l'instance EC2 de la démo.
# À coller dans « Advanced details → User data » au lancement de l'instance. Il tourne UNE
# fois, en root, au premier boot. Journal : /var/log/cloud-init-output.log
#
# Il prépare la machine sans rien démarrer : le `.env` du serveur porte les mots de passe et
# ne doit jamais passer par ici (les user data sont lisibles par quiconque a accès à la
# console EC2, et restent consultables après coup).
#
# Cible : Ubuntu Server 24.04 LTS, t3.small (2 Go de RAM).
set -euxo pipefail

# --- 2 Go de swap ---------------------------------------------------------------------
# Keycloak + Spring + Postgres tiennent dans 2 Go, mais le build Maven de l'image, lui,
# dépasse : sans swap, le noyau tue le build (OOM) sans message clair dans compose.
if [ ! -f /swapfile ]; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# --- Docker Engine + plugin compose, depuis le dépôt officiel Docker -------------------
# Le paquet docker.io d'Ubuntu n'a pas le plugin compose v2 (`docker compose`).
apt-get update
apt-get install -y ca-certificates curl git
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] \
https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  > /etc/apt/sources.list.d/docker.list
apt-get update
apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker
usermod -aG docker ubuntu

# --- Le code ---------------------------------------------------------------------------
# Dépôt public : aucun identifiant nécessaire. Branche master = ce qui a passé la CI.
if [ ! -d /home/ubuntu/spring_securite ]; then
  sudo -u ubuntu git clone --branch master https://github.com/viamarinha/spring_securite.git \
    /home/ubuntu/spring_securite
fi
