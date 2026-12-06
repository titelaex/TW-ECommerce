# Arhitectura: `api-gateway`, `payment-service` și `payments_db`

Document de lucru pentru gateway și plăți. Completează [README](../README.md) și [arhitectura order / notification](order-notification-architecture.md). Urmează planul de implementare din 02.11.2026, adaptat la convențiile echipei (database-per-service, port publicat doar pe gateway).

---

## 1. Locul în sistem

```mermaid
flowchart LR
    Client -- "HTTP + Bearer token Firebase" --> GW["api-gateway<br/>:8080, singurul port public"]
    GW -- "verifyIdToken" --> FB["Firebase Auth"]
    GW -- "/api/users/**" --> US["user-service"]
    GW -- "/api/products/**, /api/categories/**" --> PS["product-service"]
    GW -- "/api/inventory/**" --> INV["inventory-service"]
    GW -- "/api/cart/**" --> CS["cart-service"]
    GW -- "/api/orders/**" --> OS["order-service"]
    GW -- "/api/payments/**" --> PAY["payment-service"]
    GW -- "/api/notifications/**" --> NS["notification-service"]
    OS -- "POST /internal/payments<br/>POST /internal/payments/{id}/refund" --> PAY
    PAY --> PDB[(payments-db<br/>PostgreSQL)]
```

- Clientul vorbește doar cu gateway-ul. Rutele `/internal/**` nu sunt rutate și sunt refuzate explicit cu 403: plata se face numai din `order-service`, în rețeaua Docker.
- Gateway-ul adaugă header-ele de identitate. Microserviciile au încredere în ele pentru că nu sunt accesibile din afara rețelei Docker.
- `payments_db` există și în containerul comun vechi `postgres` (din `init-databases.sql`), dar `payment-service` folosește doar containerul propriu `payments-db`.

### Cerințele din fișa de evaluare și unde sunt acoperite

| Cerință | Cum o respectă `api-gateway` / `payment-service` |
|---|---|
| Database-per-service | Container PostgreSQL propriu: `payments-db` (`payments_db`, volum `payments-data`). Tabela `payments` e creată de Hibernate (`ddl-auto: update`), cu indexul unic `uq_payments_order_id`. |
| Fără FK între baze | `orderId` și `userId` sunt ID-uri logice (coloane simple). |
| Punct unic de intrare | `api-gateway` e singurul container cu `ports` (`${GATEWAY_PORT:-8080}:8080`). `payment-service` și `payments-db` au doar `expose`. |
| Securitate la perimetru | `BlockInternalRoutesFilter` refuză cu 403 orice cale cu un segment `internal`, inclusiv variante codate (`/%69nternal`), cu parametri (`/internal;x=1`) sau cu `..`. `FirebaseAuthFilter` șterge orice `X-User-*` trimis de client. |
| Rutare statică / Eureka | Rutele gateway-ului indică numele containerelor (ex. `http://payment-service:8086`) și pot fi suprascrise prin variabile de mediu. `EUREKA_CLIENT_ENABLED=false` până există `discovery-server`. |
| Docker Compose + healthcheck | `payment-service` așteaptă `payments-db` healthy; `api-gateway` așteaptă toate serviciile healthy; toate au healthcheck pe `/actuator/health`. |
| Dockerfile optimizat | Același ca la `order-service`: multi-stage, cache Maven (BuildKit), layere Spring Boot, JRE Alpine, user non-root. Cheia Firebase nu intră în imagine (volum read-only din `./secrets`). |
| Teste JUnit + Mockito, coverage > 60% | `payment-service`: 59 de teste, 94% din linii acoperite. `api-gateway`: 74 de teste (filtrele, CORS, serviciu oprit, configurarea Firebase, plus rutarea verificată cap-coadă cu un microserviciu fals). JaCoCo oprește build-ul la `mvn verify` sub 60%. |

### Decizii

| Întrebare | Decizie |
|---|---|
| De unde vin `userId` și rolul? | Din token-ul Firebase verificat de gateway: UID-ul → `X-User-Id`, custom claim-ul `role` → `X-User-Role` (implicit `CUSTOMER`), email-ul → `X-User-Email`. |
| Ce rute sunt publice? | `GET` pe `/api/products/**`, `/api/categories/**` (catalogul) și `/api/inventory/**` (stocul unui produs), `OPTIONS` (preflight CORS), `/actuator/health` și `/actuator/info`. Excepție: `GET /api/products/mine` (produsele vânzătorului) cere token. Restul cer token. Dacă o cerere pe o rută publică are totuși token, acesta e verificat (invalid → 401) și identitatea merge mai departe. |
| Testare fără cheia Firebase | `FIREBASE_DEV_MODE=true`: gateway-ul pornește fără cheie și acceptă doar `Bearer dev-token:<userId>:<rol>`. Implicit e oprit; cu modul dev oprit și fără cheie, gateway-ul nu pornește. |
| Plată refuzată de antifraudă | Răspuns **200** cu `status: FAILED` și `failureReason`, nu 4xx: e un rezultat normal, pe care `order-service` îl transformă în `PAYMENT_FAILED`. |
| Retry din `order-service` | O comandă are o singură plată (index unic pe `orderId`): un al doilea `POST` pentru aceeași comandă primește plata existentă, fără a doua debitare. La două cereri simultane, cea care pierde la index primește plata câștigătoare. |

---

## 2. `api-gateway`

### 2.1 Structura pachetelor

```
api-gateway/src/main/java/com/ecommerce/apigateway/
├── ApiGatewayApplication.java
├── config/
│   ├── CorsConfig.java                  originile frontend-ului (HIGHEST_PRECEDENCE + 5, inaintea autentificarii)
│   └── HttpClientConfig.java            timeout DNS scurt, pentru containere oprite
├── security/
│   ├── BlockInternalRoutesFilter.java   403 pe /internal/** (primul filtru, HIGHEST_PRECEDENCE)
│   ├── FirebaseAuthFilter.java          token -> X-User-*, rute publice, dev-token (HIGHEST_PRECEDENCE + 10)
│   ├── FirebaseConfig.java              Firebase Admin SDK; in mod dev doar dev-token
│   ├── FirebaseProperties.java          firebase.credentials-path / project-id
│   ├── TokenVerifier.java               interfata, ca filtrul sa poata fi testat fara Firebase
│   ├── AuthenticatedUser.java
│   └── UserHeaders.java
└── web/
    ├── AuthController.java              GET /api/auth/me: ce utilizator a extras gateway-ul din token
    └── ServiceDownHandler.java          microserviciu oprit -> 503, nu 500
```

### 2.2 Ce se întâmplă cu o cerere

1. `BlockInternalRoutesFilter`: dacă un segment al căii, după decodare, e `internal` sau `..` → **403**, fără să mai verifice token-ul.
2. `CorsWebFilter`: răspunde la preflight și adaugă header-ele CORS, inclusiv pe 401. Originile permise vin din `CORS_ALLOWED_ORIGINS` (implicit porturile de dev 3000, 5173, 4200); altă origine → **403**.
3. `FirebaseAuthFilter`: șterge `X-User-*` primite de la client. O rută publică merge mai departe. Altfel cere `Authorization: Bearer <token>`: lipsă sau invalid → **401**; valid → adaugă `X-User-Id`, `X-User-Role`, `X-User-Email`.
4. Spring Cloud Gateway rutează către microserviciu (tabelul de mai jos). Cale fără rută → **404**. Serviciu oprit → **503**. Serviciu care nu răspunde în 10 s (40 s pentru `/api/orders/**`) → **504**.

Filtrele sunt `WebFilter`, nu `GlobalFilter`: rulează și pentru căile fără rută (`/internal/**`) și pentru endpoint-urile gateway-ului (`/api/auth/me`).

### 2.3 Rute

| Cale | Serviciu (în Docker) | Fără token |
|---|---|---|
| `/api/users/**` | `user-service:8081` | – |
| `/api/products/**`, `/api/categories/**` | `product-service:8082` | doar `GET`, fără `/api/products/mine` |
| `/api/inventory/**` | `inventory-service:8083` | doar `GET` (stocul); `PUT /api/inventory/{productId}/stock` cere token |
| `/api/cart/**` | `cart-service:8084` | – |
| `/api/orders/**` | `order-service:8085` | – |
| `/api/payments/**` | `payment-service:8086` | – |
| `/api/notifications/**` | `notification-service:8088` | – |
| `/api/auth/me` | gateway-ul însuși | – |
| `/internal/**` | **blocat (403)** | – |

---

## 3. `payment-service`

### 3.1 Structura pachetelor

```
payment-service/src/main/java/com/ecommerce/paymentservice/
├── PaymentServiceApplication.java
├── web/
│   ├── InternalPaymentController.java   /internal/payments (apelat doar de order-service)
│   ├── PaymentController.java           /api/payments (prin gateway)
│   └── UserHeaders.java                 numele header-elor + roluri
├── service/
│   ├── PaymentService.java              procesare idempotenta, refund, reguli de acces
│   ├── FraudCheckService.java           regulile antifrauda -> FraudCheckResult
│   └── FraudProperties.java             payment.fraud.* din application.yml
├── domain/
│   ├── Payment.java                     entitate JPA, @Version, tranzitii markSucceeded / markFailed / markRefunded
│   └── PaymentStatus.java
├── repository/PaymentRepository.java
├── dto/                                 PaymentRequest, PaymentResponse, RefundRequest
└── exception/                           excepții + GlobalExceptionHandler (ProblemDetail)
```

### 3.2 Fluxul unei plăți

```mermaid
sequenceDiagram
    participant OS as order-service
    participant PS as payment-service
    participant DB as payments-db
    OS->>PS: POST /internal/payments {orderId, userId, amount, currency}
    PS->>DB: există o plată pentru orderId?
    alt există (retry)
        DB-->>PS: plata existentă
        PS-->>OS: 200, aceeași plată
    else nu există
        PS->>PS: FraudCheckService.evaluate
        PS->>DB: INSERT cu SUCCEEDED (TXN-...) sau FAILED (motiv)
        opt index unic încălcat (cerere simultană)
            PS->>DB: recitește plata câștigătoare
        end
        PS-->>OS: 200 {paymentId, status, failureReason, txnRef, ...}
    end
```

Regulile antifraudă, în ordine (prima care pică dă `failureReason`):
1. suma > 0: „Suma trebuie sa fie pozitiva”
2. moneda e RON / EUR / USD / GBP: „Moneda neacceptata: X”
3. suma convertită în RON ≤ 50.000 (cursuri aproximative în `payment.fraud.ron-rates`): „Suma depaseste limita de 50000 RON”
4. utilizatorul nu e în `PAYMENT_BLOCKED_USERS`: „Cont blocat”

### 3.3 Mașina de stări

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> SUCCEEDED: antifrauda OK (TXN-...)
    PENDING --> FAILED: antifrauda refuză (motiv)
    SUCCEEDED --> REFUNDED: refund la anularea comenzii
    FAILED --> [*]
    REFUNDED --> [*]
```

Orice altă tranziție (ex. refund pe o plată `FAILED`) → `InvalidPaymentStateException` → **409**. Un al doilea refund pe o plată deja `REFUNDED` întoarce plata, fără eroare.

### 3.4 Model de date (`payments_db`)

| `payments` | |
|---|---|
| `id` UUID PK | |
| `order_id` | **UNIQUE** (`uq_payments_order_id`): o plată per comandă |
| `user_id` (Firebase UID) | index cu `created_at` (`idx_payments_user_created`), pentru istoric |
| `amount` `numeric(12,2)`, `currency` (3 caractere) | |
| `status` | `PENDING` / `SUCCEEDED` / `FAILED` / `REFUNDED` |
| `failure_reason` | motivul refuzului |
| `transaction_reference` | `TXN-<uuid>` pentru plățile reușite |
| `version` (optimistic lock), `created_at`, `updated_at` | |

### 3.5 API

| Metodă | Cale | Cine | Descriere |
|---|---|---|---|
| POST | `/internal/payments` | order-service | `{orderId, userId, amount, currency}` → 200 cu plata (`SUCCEEDED` sau `FAILED`). Câmp lipsă sau format greșit → 400. |
| GET | `/internal/payments/{id}` | order-service | Detaliile plății. |
| GET | `/internal/payments/orders/{orderId}` | order-service | Plata unei comenzi; 404 dacă nu există. |
| POST | `/internal/payments/{id}/refund` | order-service | `{reason}` → `REFUNDED`; 409 dacă plata nu e `SUCCEEDED`. |
| GET | `/api/payments/my-history` | user | Plățile userului din token, cele mai noi primele. |
| GET | `/api/payments/{id}` | proprietar / admin | Detaliile plății; 403 pentru alt utilizator. |

Răspunsul (`PaymentResponse`): `{paymentId, orderId, userId, amount, currency, status, failureReason, txnRef, createdAt}`.

### 3.6 Contractul cu `order-service`

- `PaymentClient.pay` trimite `ClientDtos.PaymentRequest(orderId, userId, amount, currency)` și citește `ClientDtos.PaymentResponse(paymentId, status, failureReason)`. Răspunsul nostru are aceleași câmpuri plus altele, pe care Jackson le ignoră. Contractul din [order-notification-architecture.md](order-notification-architecture.md) §2.6 e respectat fără modificări.
- La anularea unei comenzi plătite, `PaymentClient.refund` apelează `POST /internal/payments/{paymentId}/refund` cu body `{"reason": "Comanda anulata"}`. Se poate repeta fără efecte în plus.
- Dacă răspunsul plății se pierde, `PaymentClient.findByOrder` întreabă: `GET /internal/payments/orders/{orderId}` arată dacă plata a trecut (200, cu status) sau nu a ajuns deloc (404), înainte de a elibera stocul. Și un retry pe `POST /internal/payments` e sigur, pentru că e idempotent.

---

## 4. Ce mai e de implementat

- [ ] `discovery-server` (Eureka), apoi `EUREKA_CLIENT_ENABLED=true` și rute `lb://nume-serviciu` în gateway.
- [ ] Primul `ADMIN`: custom claim-ul `role` trebuie pus o dată manual în Firebase (script de admin). Apoi adminul schimbă rolurile prin `PATCH /api/users/{id}/role`.
- [ ] Flyway în loc de `ddl-auto: update`.

---

## 5. Rulare

```bash
# Tot ecosistemul, din rădăcina repo-ului (gateway-ul pornește după ce serviciile sunt healthy)
docker compose up -d --build

# Teste unitare + raport coverage (target/site/jacoco/index.html); mvn verify verifică și pragul de 60%
cd payment-service && mvn verify
cd api-gateway && mvn verify

# Din IDE: doar baza, publicată pe localhost:5438
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d payments-db
```

Fără cheia Firebase, în `.env` din rădăcină: `FIREBASE_DEV_MODE=true` (și `GATEWAY_PORT=8081` dacă portul 8080 e ocupat).

O plată de test fără cart / inventory, care simulează apelul din `order-service` din interiorul rețelei Docker:

```bash
docker compose exec api-gateway wget -qO- --header "Content-Type: application/json" \
  --post-data '{"orderId":"11111111-1111-1111-1111-111111111111","userId":"buyer-1","amount":100.00,"currency":"RON"}' \
  http://payment-service:8086/internal/payments
```

Apoi, prin gateway: `GET /api/payments/my-history` cu `Authorization: Bearer dev-token:buyer-1:CUSTOMER`.

Colecția Postman (toate cererile prin gateway, port 8080): [postman/payment-gateway.postman_collection.json](../postman/payment-gateway.postman_collection.json).
