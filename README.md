# TP 25 — Conteneurisation des Microservices avec Docker et Consul

Ce TP met en place une architecture microservices complète — **Gateway**, **Service Client**,
**Service Voiture**, **MySQL**, **Consul** et **phpMyAdmin** — entièrement orchestrée par
**Docker Compose**, chaque service étant emballé dans sa propre image.

L'objectif : démarrer toute la plateforme avec une seule commande, laisser **Consul** assurer
la découverte de services, et vérifier que les microservices se trouvent par leur **nom
logique** (DNS Docker) et non par une adresse IP codée en dur.

---

## 1. Architecture de la plateforme

| Conteneur | Rôle | Port hôte |
|---|---|---|
| `mysql-container1` | Base de données relationnelle | 3306 |
| `consul-container` | Annuaire de découverte de services | 8500 |
| `gateway-service` | Passerelle d'entrée, routage `lb://` | 8888 |
| `client-service` | Microservice clients (port 8088) | 8088 |
| `voiture-service` | Microservice voitures (port 8089) | 8089 |
| `phpmyadmin` | Interface d'administration MySQL | 8081 |

Les six conteneurs partagent le réseau bridge **`microservices-network`**. Sur ce réseau,
`mysql` et `consul` sont des noms résolvables : c'est la clé qui remplace tous les `localhost`.

---

## 2. Dockerfile multi-stage

Chaque module possède son propre `Dockerfile`, construit en deux étapes pour ne pas embarquer
Maven ni les sources dans l'image finale.

```dockerfile
FROM maven:3.8.4-openjdk-17 AS builder
WORKDIR /app
COPY ./src ./src
COPY ./pom.xml .
RUN mvn clean package

FROM eclipse-temurin:17-jdk-alpine
VOLUME /tmp
COPY --from=builder /app/target/*.jar client-service.jar
ENTRYPOINT ["java","-jar","/client-service.jar"]
```

- **Étape `builder`** : image Maven + JDK 17, on y compile l'application.
- **Étape finale** : simple JRE Alpine, on ne copie que le `.jar` produit.

> **Note technique.** Le TP indique l'image `openjdk:17-jdk-alpine` comme base d'exécution.
> Cette image a été retirée de Docker Hub (`not found` au build), elle est remplacée ici par
> `eclipse-temurin:17-jdk-alpine`, équivalent JDK 17 Alpine. De même, `COPY ${JAR_FILE}`
> a été remplacé par `COPY --from=builder /app/target/*.jar`, car le jar est produit dans le
> stage `builder` et n'existe pas dans le contexte local : sans `--from`, Docker répond
> `lstat /target: no such file or directory`.

Seul le nom du jar change d'un module à l'autre (`client-service.jar`,
`voiture-service.jar`, `gateway-service.jar`).

### Construction de l'image

![Construction de l'image client-service](docs/01-docker-build.png)

La sortie du build montre la résolution des deux stages, l'exécution de `mvn clean package`
dans le stage `builder`, puis l'export de l'image finale. Les dépendances Maven et le JDK
complet ne se retrouvent **pas** dans l'image livrée : seuls le JRE et le jar y figurent.

---

## 3. Orchestration avec docker-compose.yml

```yaml
version: '3'

services:
  mysql:
    image: mysql:latest
    container_name: mysql-container1
    environment:
      MYSQL_ROOT_PASSWORD: root
    ports:
      - "3306:3306"
    networks:
      - microservices-network

  consul:
    image: consul:1.15.4
    container_name: consul-container
    ports:
      - "8500:8500"
    networks:
      - microservices-network

  client-service:
    build:
      context: ./clientService
    ports:
      - "8088:8088"
    depends_on:
      - mysql
      - consul
      - gateway-service
    environment:
      SPRING_CLOUD_CONSUL_HOST: consul
      SPRING_CLOUD_CONSUL_PORT: 8500
      SPRING_CLOUD_CONSUL_DISCOVERY_ENABLED: 'true'
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/Micro_ClientDB?createDatabaseIfNotExist=true
      SPRING_DATASOURCE_USERNAME: root
      SPRING_DATASOURCE_PASSWORD: root

networks:
  microservices-network:
    driver: bridge
```

Le point le plus important du TP est visible dans la variable `SPRING_DATASOURCE_URL` :

```
jdbc:mysql://mysql:3306/Micro_ClientDB?createDatabaseIfNotExist=true
              ^^^^^
```

L'hôte est **`mysql`**, le nom du service Compose, et non `localhost`. Dans un conteneur,
`localhost` désigne le conteneur lui-même : l'application chercherait MySQL à l'intérieur de
son propre espace et obtiendrait `Connection refused`. Docker fournit un DNS interne qui
résout `mysql` vers l'IP du conteneur de base de données sur le réseau bridge.

### Démarrage

```bash
docker compose up -d --build
```

### État des conteneurs

![docker compose ps](docs/06-docker-compose-ps.png)

Les six conteneurs sont `Up`. Les trois services applicatifs exposent bien leurs ports sur
l'hôte : 8888 pour la gateway, 8088 pour le client, 8089 pour la voiture. `depends_on`
garantit l'ordre de démarrage, mais **pas** la disponibilité : Consul et MySQL démarrent
avant les services Java, ce qui évite la majorité des erreurs de connexion.

### Images produites

![Images Docker construites](docs/07-docker-images.png)

Trois images applicatives ont été construites à partir des `Dockerfile` locaux ; les images
`mysql`, `consul` et `phpmyadmin` sont tirées du registre.

---

## 4. Le réseau Docker

![Réseau microservices-network](docs/13-reseau-docker.png)

L'inspection du réseau montre les six conteneurs connectés au même bridge, chacun avec une
adresse `172.23.0.x`. C'est ce réseau qui rend les noms `mysql`, `consul`, `service-voiture`
résolvables entre conteneurs. Les services Java s'y enregistrent avec leur IP interne
(172.23.0.6 pour la voiture), et non avec `localhost`.

---

## 5. Enregistrement automatique dans Consul

Une fois les services démarrés, Consul doit lister les trois applications.

![Catalogue de services Consul](docs/02-consul-catalog-services.png)

Le catalogue renvoie `consul`, `gateway-service`, `service-client` et `service-voiture`.
Les trois microservices se sont enregistrés **tout seuls** au démarrage grâce à
`spring-cloud-starter-consul-discovery` — aucune configuration manuelle dans l'interface.

### Vérification de l'état de santé

Consul interroge périodiquement `/actuator/health` de chaque service.

**Service Voiture**

![Santé du service voiture](docs/03-consul-health-voiture.png)

**Service Client**

![Santé du service client](docs/04-consul-health-client.png)

**Gateway**

![Santé de la gateway](docs/05-consul-health-gateway.png)

Pour les trois services, le check `service:<nom>-<port>` est en **`passing`** et la sortie
montre `HTTP GET http://172.23.0.x:PORT/actuator/health: 200`. On retrouve dans le détail du
health du service client les composants `consul`, `db` (MySQL), `discoveryComposite` et
`diskSpace`, tous `UP`.

> Observation : juste après un `docker compose restart`, le check passe quelques secondes en
> `critical` (le temps que Tomcat réponde) puis repasse en `passing`. C'est le comportement
> attendu d'une sonde de santé.

---

## 6. Vérification des bases de données

La base MySQL doit contenir les deux schémas créés automatiquement par
`?createDatabaseIfNotExist=true`.

![Bases de données dans phpMyAdmin](docs/11-phpmyadmin-bases.png)

phpMyAdmin (connecté à l'hôte `mysql`, utilisateur `root`) liste bien
**`Micro_ClientDB`** et **`Micro_VoitureDB`**. Les deux bases ont été créées au premier
démarrage des services, sans aucune commande SQL manuelle.

![Table voiture dans phpMyAdmin](docs/12-phpmyadmin-voitures.png)

La table `voiture` de `Micro_VoitureDB` contient les quatre lignes insérées au démarrage.
La même vérification sur `Micro_ClientDB` donne trois clients.

---

## 7. Vérification des trois points d'accès

Le TP demande de tester les ports 8888 (Gateway), 8088 (Client) et 8089 (Voiture).

![Appels HTTP directs et via la gateway](docs/08-appels-api.png)

| Appel | Résultat |
|---|---|
| `GET :8089/api/voitures/info` | `Service Voiture (service-voiture) - 4 voitures en base` |
| `GET :8088/api/clients/info` | `Service Client (service-client) - 3 clients en base` |
| `GET :8088/api/clients/1/voitures` | renvoie les 2 voitures du client 1 |
| `GET :8888/clients/api/clients/info` | passe par la gateway → réponse du service client |
| `GET :8888/voitures/api/voitures/info` | passe par la gateway → réponse du service voiture |

Les deux derniers appels sont les plus significatifs : la gateway reçoit la requête sur
`:8888` et la **route vers `lb://service-client`** ou `lb://service-voiture`. Aucune IP
n'apparaît dans la configuration des routes — le nom logique est résolu par Consul, qui
retourne l'adresse interne du conteneur.

L'appel `:8088/api/clients/1/voitures` est un appel **inter-services** : le service client
appelle le service voiture via Feign en utilisant le nom `service-voiture`. Il retourne bien
les voitures, ce qui prouve que la résolution DNS + Consul fonctionne entre deux conteneurs.

---

## 8. Mini-défi : observation des logs de la gateway

![Logs de la gateway](docs/09-logs-gateway.png)

`docker compose logs -f gateway-service` permet de suivre le cycle de vie complet :

1. démarrage de `GatewayServiceApplication` sur Netty (port 8888) ;
2. connexion au serveur Consul (`SPRING_CLOUD_CONSUL_HOST: consul`) ;
3. enregistrement du service `gateway-service` avec son IP interne ;
4. chargement des routes `lb://service-client` et `lb://service-voiture`.

Les logs confirment que la gateway ne connaît **que des noms logiques** : c'est Consul qui
fournit la correspondance vers les adresses réelles, à chaque requête.

---

## 9. Synthèse

| Notion | Ce que le TP démontre |
|---|---|
| **Isolation** | Chaque microservice tourne dans son conteneur, avec ses propres dépendances |
| **Reproductibilité** | Le `Dockerfile` multi-stage produit toujours la même image |
| **Orchestration** | `docker compose up -d --build` démarre les 6 conteneurs dans le bon ordre |
| **DNS Docker** | `jdbc:mysql://mysql:3306/...` remplace `localhost` — indispensable entre conteneurs |
| **Découverte** | Consul enregistre et vérifie automatiquement les 3 services (`passing`) |
| **Routage** | La gateway route par nom logique (`lb://`), sans adresse fixe |
| **Persistence** | Les bases `Micro_ClientDB` et `Micro_VoitureDB` sont créées automatiquement |

Le résultat concret : plus aucune adresse IP n'est nécessaire, ni dans les configurations
ni dans le code. Que le conteneur voiture change d'adresse au prochain redémarrage, la
plateforme continue de fonctionner — Consul met simplement à jour la correspondance.

---

## 10. Reproductibilité

```bash
# 1. Construire et démarrer l'ensemble
docker compose up -d --build

# 2. Vérifier l'état
docker compose ps

# 3. Attendre l'enregistrement dans Consul puis vérifier
curl http://localhost:8500/v1/catalog/services

# 4. Tester les points d'accès
curl http://localhost:8089/api/voitures/info
curl http://localhost:8088/api/clients/info
curl http://localhost:8888/clients/api/clients/info

# 5. Admin MySQL
# http://localhost:8081  -> serveur "mysql", utilisateur root / root

# 6. Arrêter
docker compose down
```

### Remarque sur le premier démarrage

`depends_on` ordonne le démarrage mais ne garantit pas que MySQL soit prêt à accepter les
connexions. Au tout premier lancement, il est possible que les services Java démarrent
quelques secondes avant que MySQL n'ouvre le port 3306, ce qui produit une
`CommunicationsException` / `Connection refused` dans leurs logs. Dans ce cas :

```bash
docker compose restart voiture-service client-service
```

Le redémarrage (prévu à l'étape 8 du TP) suffit : MySQL est alors prêt et Consul enregistre
immédiatement les deux services.

---

*TP réalisé avec Spring Boot 3.2.4, Spring Cloud 2023.0.0, Java 17, Docker 28.5.1 et
Docker Compose v2.40. Captures d'écran issues de l'exécution réelle de la plateforme.*
