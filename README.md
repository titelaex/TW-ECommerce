# Platformă E-Commerce bazată pe microservicii

## 1. Despre Proiect (Prezentare generală)

Aplicația noastră este un marketplace unde vânzătorii independenți își pot lista produsele, iar clienții le pot descoperi și cumpăra într-un mod sigur și rapid.

- **Cumpărătorii:** Navighează prin categorii, caută și compară produse, le adaugă în coș, finalizează comanda printr-un checkout sigur și își pot accesa istoricul comenzilor sau urmări stadiul livrării.
- **Vânzătorii:** Adaugă sau șterg produse, își actualizează prețurile și stocurile, și își urmăresc încasările.
- **Administratorii:** Au rolul de a modera platforma.

O parte critică a sistemului este felul în care gestionăm stocul la checkout: am gândit platforma astfel încât să nu permită supra-vânzarea. Dacă a mai rămas un singur produs în stoc și doi clienți dau comandă simultan, sistemul se asigură că o singură comandă va fi procesată cu succes.

### Rolurile Microserviciilor

| Microserviciu | Funcționalitate |
|---------------|------------------|
| `discovery-server` | Funcționează ca un registru (Server Eureka) unde se anunță toate serviciile noastre. |
| `api-gateway` | Punctul unic de intrare pentru client; aici verificăm autentificarea (token-ul Firebase) și rutăm cererile mai departe. |
| `user-service` | Ține profilurile și rolurile (client / vânzător / admin). Autentificarea propriu-zisă e delegată către Firebase. |
| `product-service` | Tot ce ține de catalog: produse, categorii, căutare. |
| `inventory-service` | Gestionează stocurile și se ocupă de blocarea/rezervarea strictă a cantităților la checkout. |
| `cart-service` | Gestionează coșul de cumpărături și modificarea cantităților din el. |
| `order-service` | Inima fluxului de cumpărare: plasează comenzile, gestionează statusul lor și furnizează **istoricul comenzilor** (printr-un endpoint simplu în baza sa de date). |
| `payment-service` | Procesează plățile și face verificările de bază pentru a detecta fraudele. |
| `notification-service`| Trimite alerte și confirmări utilizatorilor folosind Firebase Cloud Messaging. |

---

## 2. Diagrama arhitecturală

```mermaid
flowchart LR
    Client["Client"] -- "login" --> FA["Firebase<br/>Authentication"]
    Client -- "cereri HTTP + token" --> GW["API Gateway"]

    GW -. "descoperă servicii" .-> EU["Eureka<br/>Discovery Server"]

    GW --> US["user-service"]
    GW --> PS["product-service"]
    GW --> CS["cart-service"]
    GW --> OS["order-service"]
    GW --> IS
    GW --> PAY
    GW --> NS

    OS --> IS["inventory-service"]
    OS --> PAY["payment-service"]
    OS --> NS["notification-service"]
    CS --> PS
    IS --> PS
    OS --> CS

    US -. "înregistrare" .-> EU
    PS -.-> EU
    IS -.-> EU
    CS -.-> EU
    OS -.-> EU
    PAY -.-> EU
    NS -.-> EU

    US --> DB1[(users_db)]
    PS --> DB2[(products_db)]
    IS --> DB3[(inventory_db)]
    CS --> DB4[(carts_db)]
    OS --> DB5[(orders_db)]
    PAY --> DB6[(payments_db)]
    NS --> DB7[(notifications_db)]

    NS --> FCM["Firebase<br/>Cloud Messaging"]
    FCM -. "notificări push" .-> Client
```

**Fluxul unei cereri:**
Aplicația se autentifică prin Firebase și primește un token. Toate cererile pleacă spre API Gateway împreună cu acest token. Gateway-ul îl validează, după care folosește Eureka pentru a afla adresa microserviciului de care are nevoie și direcționează cererea. Fiecare microserviciu scrie doar în propria bază de date, iar când are nevoie de informații externe, apelează celelalte servicii tot via Eureka.

**Exemplu - checkout:**
Când utilizatorul finalizează comanda, `order-service` preia inițiativa și îi cere `inventory-service`-ului să rezerve stocul necesar. Apoi, clientul este pasat către `payment-service` pentru plată. Dacă plata reușește, comanda e confirmată și `notification-service` îi trimite un mesaj push cumpărătorului prin Firebase. Dacă plata eșuează, rezervarea stocului este anulată instantaneu.

---

## 3. Tehnologiile cu care lucrăm

| Componentă | Tehnologii alese |
|------------|------------------|
| Microservicii | Java 21, Spring Boot 3, Maven |
| Service Discovery | Spring Cloud Netflix Eureka |
| API Gateway | Spring Cloud Gateway |
| Comunicare internă | REST (Spring RestClient cu Spring Cloud LoadBalancer) |
| Autentificare | Firebase Authentication (token verificat prin Firebase Admin SDK) |
| Notificări | Firebase Cloud Messaging |
| Baze de date | PostgreSQL, Spring Data JPA |
| Containerizare | Docker, Docker Compose |
| Testare | JUnit 5 + Mockito (coverage JaCoCo > 60%), Postman |

---

## 4. Lista de neclarități 

- **Baza de date:** Folosim un singur container PostgreSQL cu mai multe baze de date logice sau câte un container per serviciu?

- **Reziliență:** Ce se întâmplă cu comunicarea dintre servicii dacă serverul Eureka nu mai este disponibil?

- **Comunicare User ID:** Cum transmitem informațiile despre utilizator (id, rol) de la Gateway către microservicii?

- **Rutare:** Configurăm rutele manual sau le generăm automat pe baza serviciilor din Eureka?

---

## 5. Rulare locală

Avem nevoie doar de [Docker Desktop](https://www.docker.com/products/docker-desktop/) pornit. Totul e descris în [docker-compose.yml](docker-compose.yml), din rădăcina repo-ului.

### Tot backend-ul în Docker

```bash
docker compose up -d --build
```

Construiește imaginile serviciilor din `Dockerfile`-ul fiecăruia și le pornește în ordine: fiecare serviciu așteaptă până când baza lui răspunde la healthcheck.

- **Database-per-service:** fiecare microserviciu are containerul PostgreSQL propriu (`orders-db`, `notifications-db`, …). Serviciile nu partajează baze și nu au FK între ele, ci se referă doar prin ID-uri logice.
- **Securitate la perimetru:** microserviciile și bazele lor **nu** au porturi publicate pe host. Din exterior (Postman / frontend) se intră doar prin `api-gateway` pe `http://localhost:8080`. În rețeaua Docker serviciile se găsesc după numele containerului (ex. `http://order-service:8085`, `orders-db:5432`).
- **Eureka:** până apare `discovery-server`, apelurile între servicii folosesc adrese statice (numele containerelor). După aceea se pune `EUREKA_CLIENT_ENABLED=true`.
- **api-gateway:** verifică token-ul Firebase, șterge orice `X-User-*` venit de la client și pune `X-User-Id` / `X-User-Role` din token. Refuză cu 403 orice cale `/internal/**`. Cheia de service account se pune în `secrets/firebase-service-account.json` (nu se urcă pe git). Fără cheie, doar pentru teste locale: `FIREBASE_DEV_MODE=true` în `.env` din rădăcină (copiat din [.env.example](.env.example)) și header-ul `Authorization: Bearer dev-token:<userId>:<rol>`. Dacă portul 8080 e ocupat: `GATEWAY_PORT=8081` în același `.env`.
- **Frontend (CORS):** gateway-ul acceptă cereri din browser de pe `localhost:3000`, `5173` și `4200`. Altă adresă: `CORS_ALLOWED_ORIGINS` în `.env`.
- **user-service** folosește aceeași cheie Firebase, ca adminul să poată schimba roluri. Cu `FIREBASE_DEV_MODE=true` pornește fără ea, iar rolurile se salvează doar în `users_db`.
- Containerul `postgres` (port 5433) e baza comună veche. Nu o mai folosește niciun serviciu, deci nu mai pornește implicit: `docker compose --profile legacy up -d postgres`.

### Doar bazele de date (serviciile rulate din IDE)

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d orders-db notifications-db
```

[docker-compose.dev.yml](docker-compose.dev.yml) publică bazele doar pe `127.0.0.1`: `orders-db` pe **5434**, `notifications-db` pe **5435**, `products-db` pe **5436**, `inventory-db` pe **5437**, `payments-db` pe **5438**, `users-db` pe **5439**, `carts-db` pe **5440**, cu userul și parola `postgres`. Valorile implicite din `application.yml` indică deja aceste porturi, deci serviciile merg fără configurare suplimentară. Cine vrea alt PostgreSQL copiază `.env.example` în `.env` în folderul serviciului și completează `DB_URL` / `DB_PASSWORD`.

### Teste

```bash
cd order-service && mvn test        # sau mvn verify: oprește build-ul dacă coverage < 60%
```

Testele unitare (JUnit 5 + Mockito) mock-uiesc repository-urile și clienții REST, deci nu au nevoie de PostgreSQL sau de alte servicii. Raportul de coverage JaCoCo: `target/site/jacoco/index.html`.

Fluxul complet de cumpărare (categorie → produs → stoc → coș → comandă → plată → anulare cu refund), prin gateway, cu toate serviciile: [postman/flux-complet.postman_collection.json](postman/flux-complet.postman_collection.json). Cererile se rulează în ordine, cu `FIREBASE_DEV_MODE=true`.

Colecția Postman pentru `order-service` și `notification-service`, cu toate cererile prin gateway: [postman/order-notification.postman_collection.json](postman/order-notification.postman_collection.json).

Colecția Postman pentru `api-gateway` și `payment-service`: [postman/payment-gateway.postman_collection.json](postman/payment-gateway.postman_collection.json). Arhitectura lor: [docs/payment-gateway-architecture.md](docs/payment-gateway-architecture.md).

| Comandă | Ce face |
|---------|---------|
| `docker compose up -d --build` | Pornește toate bazele și toate serviciile |
| `docker compose ps` | Starea containerelor (inclusiv `healthy`) |
| `docker compose logs -f order-service` | Afișează log-urile unui serviciu |
| `docker compose down` | Oprește tot; datele rămân în volume |
| `docker compose down -v` | Oprește tot și **șterge toate datele**; la următorul `up` bazele se recreează goale |

Dacă rulați un serviciu din IDE în timp ce containerul lui merge, opriți containerul cu `docker compose stop order-service`.

Scriptul [docker/postgres/init-databases.sql](docker/postgres/init-databases.sql) creează bazele din containerul comun `postgres` și rulează doar când volumul e gol. Containerele `<serviciu>-db` își creează singure baza (`POSTGRES_DB`).
