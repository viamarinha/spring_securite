# syntax=docker/dockerfile:1

# ===========================================================================
# Étage 1 — compilation
#
# Jeté à la fin du build : ni Maven, ni le JDK, ni le cache ~/.m2 (plusieurs
# centaines de Mo) ne se retrouvent dans l'image livrée.
# ===========================================================================
FROM eclipse-temurin:21-jdk AS builder

WORKDIR /build

# Le wrapper seul, d'abord. Il déclare Maven 3.9.12 en distributionType=only-script,
# donc aucun jar à versionner : le script télécharge la distribution lui-même.
# L'image utilise ainsi exactement le Maven que le projet déclare, et non celui
# qu'une image maven:* aurait figé de son côté.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

# ⚠️ chmod indispensable : mvnw était enregistré dans git en mode 100644, sans bit
# exécutable — séquelle du développement initial sous Windows, où ce bit n'est pas suivi.
# Le mode est corrigé dans le dépôt, mais on ne s'y fie pas : un contexte de build ne
# préserve pas nécessairement les permissions, et l'échec est muet (exit 126).
# Rien ne l'avait détecté jusqu'ici, la CI appelant `mvn` et non `./mvnw`.
RUN chmod +x mvnw

# ⚠️ Résolution des dépendances AVANT la copie des sources : c'est tout l'intérêt du
# découpage. Chaque instruction crée une couche, réutilisée tant que ses entrées sont
# identiques. Tant que pom.xml ne change pas, cette couche — de loin la plus lente — est
# reprise du cache, et modifier une ligne de code ne redéclenche aucun téléchargement.
# Copier src/ en premier ferait re-télécharger tout Maven à chaque commit.
RUN ./mvnw -B dependency:go-offline

COPY src/ src/

# -Dmaven.test.skip=true : ne compile même pas les tests.
# Les jouer ici serait impossible — Testcontainers exige un démon Docker, absent du
# conteneur de build — et redondant : `mvn verify` en local et le workflow GitHub Actions
# les exécutent déjà. Construire une image n'est pas l'endroit où l'on teste.
RUN ./mvnw -B package -Dmaven.test.skip=true

# ⚠️ -Djarmode=tools, et NON -Djarmode=layertools : ce dernier a disparu après Boot 3.2 et
# reste pourtant partout dans la documentation en circulation.
# Découpe le fat jar (61 Mo) en quatre répertoires ordonnés par volatilité. Mesuré sur ce
# projet : dependencies 61 Mo, spring-boot-loader 676 Ko, snapshot-dependencies 4 Ko,
# application 212 Ko. Sans ce découpage, changer une ligne de code invaliderait les 61 Mo.
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

# ===========================================================================
# Étage 2 — exécution
#
# JRE seul (~200 Mo) et non JDK (~450) : à l'exécution il n'y a besoin ni du
# compilateur, ni des outils de développement.
# ===========================================================================
FROM eclipse-temurin:21-jre AS runtime

# Un processus applicatif n'a aucune raison d'être root. En cas d'évasion du conteneur,
# l'UID du processus est celui qui est présenté à l'hôte.
RUN groupadd --system spring && useradd --system --gid spring --home /app spring

WORKDIR /app

# Les quatre couches copiées séparément, de la plus stable à la plus volatile — l'ordre
# est ce qui rend le découpage utile : seule la dernière change d'un commit à l'autre.
COPY --from=builder --chown=spring:spring /build/extracted/dependencies/ ./
COPY --from=builder --chown=spring:spring /build/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=spring:spring /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=spring:spring /build/extracted/application/ ./

USER spring

EXPOSE 8080

# ⚠️ Pas de `java -jar` : l'extraction en couches produit un jar éclaté, pas un fichier
# .jar. Le point d'entrée est le launcher déclaré par le manifeste, que java trouve sur le
# classpath par défaut (le répertoire courant).
# Le package est `...loader.launch.JarLauncher` depuis Boot 3.2 — l'ancien
# `org.springframework.boot.loader.JarLauncher`, sans `.launch`, ne résout plus.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
