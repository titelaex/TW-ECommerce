# Arhitectura: `order-service` și `notification-service`

Document de lucru pentru cele două servicii. Completează [README](../README.md).

---

## 1. Locul celor două servicii în sistem

```mermaid
flowchart LR
    Client -- "HTTP + token Firebase" --> GW["api-gateway"]
    GW -- "X-User-Id / X-User-Role" --> OS["order-service"]
    GW -- "X-User-Id" --> NS["notification-service"]

    OS -- "GET/DELETE /internal/carts/{userId}" --> CS["cart-service"]
    OS -- "rezervare / confirmare / eliberare" --> IS["inventory-service"]
    OS -- "POST /internal/payments" --> PAY["payment-service"]
    OS -- "POST /internal/notifications" --> NS

    OS --> DB[(orders-db<br/>PostgreSQL)]
    NS --> NDB[(notifications-db<br/>PostgreSQL)]
    NS --> FCM["Firebase Cloud Messaging"]
    FCM -. push .-> Client
```

Față de diagrama din README apar două lucruri noi:
- **`order-service → cart-service`**: produsele și prețurile comenzii se citesc din coș, nu din body-ul trimis de client (altfel prețul ar putea fi modificat din frontend).
- **`notification-service → notifications-db`**: notificările și token-urile de device stau în containerul PostgreSQL propriu al serviciului (database-per-service). Firebase se folosește doar pentru trimiterea push-urilor (FCM).

### Cerințele din fișa de evaluare și unde sunt acoperite

| Cerință | Cum o respectă `order-service` / `notification-service` |
|---|---|
| Database-per-service | Câte un container PostgreSQL propriu: `orders-db` (`orders_db`) și `notifications-db` (`notifications_db`). |
| Fără FK între baze | `userId`, `productId`, `sellerId`, `reservationId`, `paymentId` sunt ID-uri logice (coloane simple, fără FK în afara serviciului). |
| Punct unic de intrare | Serviciile nu au `ports` în `docker-compose.yml`, doar `expose`; din exterior se ajunge numai prin `api-gateway` (8080). |
| Rutare statică / Eureka | `order-service` apelează celelalte servicii prin `RestClient @LoadBalanced`. Cât timp Eureka e oprit, adresele vin din `spring.cloud.discovery.client.simple.instances` (numele containerelor, ex. `http://payment-service:8086`); cu `EUREKA_CLIENT_ENABLED=true` vin din registru. |
| Docker Compose + healthcheck | Fiecare serviciu așteaptă `condition: service_healthy` pe baza lui; serviciile au și ele healthcheck pe `/actuator/health`. |
| Dockerfile optimizat | Multi-stage, cache Maven (BuildKit), layere Spring Boot separate, JRE Alpine, user non-root. |
| Teste JUnit + Mockito, coverage > 60% | `OrderServiceTest`, `NotificationServiceTest`, `DeviceServiceTest`, `FcmPushSenderTest`: repository-urile și clienții sunt mock-uiți. JaCoCo oprește build-ul la `mvn verify` sub 60%. |

### Decizii comune (propuse pentru „Lista de neclarități” din README)

| Întrebare | Propunere |
|---|---|
| Cum ajung `userId` / rolul la servicii? | Gateway-ul validează token-ul Firebase și adaugă header-ele `X-User-Id` (Firebase UID) și `X-User-Role` (`CUSTOMER` / `SELLER` / `ADMIN`). Serviciile au încredere în ele, deci **nu trebuie expuse direct în afara rețelei Docker**. Gateway-ul trebuie să șteargă orice `X-User-*` venit de la client. |
| Endpoint-uri apelate doar între servicii | Prefix `/internal/**`, pe care gateway-ul **nu îl rutează**. |
| Erori | Răspunsuri `ProblemDetail` (RFC 7807): 404 inexistent, 409 conflict de stare / stoc, 403 fără drepturi. |

---

## 2. `order-service`

### 2.1 Structura pachetelor

```
order-service/src/main/java/com/ecommerce/orderservice/
├── OrderServiceApplication.java
├── config/RestClientConfig.java      RestClient @LoadBalanced (rezolvare prin Eureka)
├── web/
│   ├── OrderController.java          endpoint-urile publice /api/orders
│   └── UserHeaders.java              numele header-elor + roluri
├── service/OrderService.java         orchestrarea checkout-ului (saga) + reguli de acces
├── domain/
│   ├── Order.java                    entitate JPA, @Version pentru optimistic locking
│   ├── OrderItem.java                snapshot produs (nume, preț la momentul comenzii)
│   ├── OrderStatus.java              mașina de stări (canTransitionTo)
│   └── ShippingAddress.java          @Embeddable
├── repository/OrderRepository.java
├── client/                           apeluri REST către celelalte servicii
│   ├── CartClient / InventoryClient / PaymentClient / NotificationClient
│   └── dto/ClientDtos.java           contractele cu celelalte servicii
├── dto/                              CheckoutRequest, OrderResponse, UpdateStatusRequest
└── exception/                        excepții + GlobalExceptionHandler
```

### 2.2 Fluxul de checkout

Apelurile către alte servicii **nu** se fac într-o tranzacție DB deschisă. Fiecare pas își salvează separat starea, ca să se vadă mereu unde a rămas comanda dacă ceva pică.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant OS as order-service
    participant CS as cart-service
    participant IS as inventory-service
    participant PAY as payment-service
    participant NS as notification-service

    C->>OS: POST /api/orders/checkout (Idempotency-Key)
    OS->>OS: există deja comandă cu cheia asta? → o returnează
    OS->>CS: GET /internal/carts/{userId}
    CS-->>OS: produse + prețuri
    OS->>OS: produs șters între timp? → 409, fără comandă
    OS->>OS: salvează Order = PENDING
    OS->>IS: POST /internal/inventory/reservations
    alt stoc insuficient (409)
        IS-->>OS: 409
        OS->>OS: REJECTED
        OS->>NS: ORDER_REJECTED
        OS-->>C: 409
    else rezervat
        IS-->>OS: reservationId
        OS->>OS: STOCK_RESERVED
        OS->>PAY: POST /internal/payments
        alt plată reușită
            OS->>IS: POST .../reservations/{id}/confirm
            OS->>OS: CONFIRMED
            OS->>CS: DELETE /internal/carts/{userId}
            OS->>NS: ORDER_CONFIRMED
        else plată eșuată
            OS->>IS: DELETE .../reservations/{id}  (compensare)
            OS->>OS: PAYMENT_FAILED
            OS->>NS: PAYMENT_FAILED
        end
        OS-->>C: 201 + comanda
    end
```

**Supra-vânzarea** se previne în `inventory-service`: rezervarea trebuie să fie atomică (ex. `UPDATE stock SET reserved = reserved + :q WHERE product_id = :id AND available - reserved >= :q`, sau lock pesimist) și să răspundă **409** dacă oricare produs nu are stoc. `order-service` doar tratează acel 409.

### 2.3 Mașina de stări

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> STOCK_RESERVED: stoc rezervat
    PENDING --> REJECTED: stoc insuficient
    PENDING --> CANCELLED
    STOCK_RESERVED --> CONFIRMED: plată reușită
    STOCK_RESERVED --> PAYMENT_FAILED: plată eșuată
    STOCK_RESERVED --> CANCELLED
    CONFIRMED --> SHIPPED: vânzător / admin
    CONFIRMED --> CANCELLED: refund + stoc repus
    SHIPPED --> DELIVERED: vânzător / admin
    REJECTED --> [*]
    PAYMENT_FAILED --> [*]
    DELIVERED --> [*]
    CANCELLED --> [*]
```

Implementată în `OrderStatus.canTransitionTo`; `Order.changeStatus` aruncă `InvalidOrderStateException` (→ 409) la o tranziție nepermisă.

### 2.4 Model de date (`orders_db`)

| `orders` | | `order_items` | |
|---|---|---|---|
| `id` UUID PK | | `id` UUID PK | |
| `user_id` (Firebase UID) | index cu `created_at` | `order_id` FK | |
| `status` | | `product_id` | |
| `total_amount`, `currency` | | `seller_id` | pentru acces vânzător |
| `shipping_address` (coloane embedded) | | `product_name` | snapshot |
| `reservation_id`, `payment_id` | | `unit_price` | snapshot |
| `failure_reason` | | `quantity` | |
| `idempotency_key` UNIQUE | | | |
| `version` (optimistic lock), `created_at`, `updated_at` | | | |

### 2.5 API public (prin gateway)

| Metodă | Cale | Cine | Descriere |
|---|---|---|---|
| POST | `/api/orders/checkout` | cumpărător | Plasează comanda din coș. Header opțional `Idempotency-Key` (trimis de frontend, ca un dublu-click să nu facă două comenzi). Body: `shippingAddress`. |
| GET | `/api/orders?page=0&size=10` | cumpărător | **Istoricul comenzilor**, cele mai noi primele. |
| GET | `/api/orders/{id}` | proprietar / vânzător implicat / admin | Detaliile comenzii. |
| POST | `/api/orders/{id}/cancel` | proprietar / admin | Anulare. Dacă e plătită: refund, apoi stocul revine. Dacă refund-ul eșuează → 503 și comanda rămâne `CONFIRMED`, ca să poată fi reîncercată. |
| PATCH | `/api/orders/{id}/status` | vânzător implicat / admin | `{"status":"SHIPPED"}` sau `DELIVERED`. `CANCELLED` (doar admin) face același lucru ca `/cancel`; alt status → 409. |

### 2.6 Contracte cu alte servicii

| Serviciu | Apel | Request | Response |
|---|---|---|---|
| cart | `GET /internal/carts/{userId}` | – | `{userId, items:[{productId, sellerId, productName, unitPrice, quantity, available}]}` |
| cart | `DELETE /internal/carts/{userId}` | – | 204 |
| inventory | `POST /internal/inventory/reservations` | `{orderId, items:[{productId, quantity}]}` | `{reservationId}`; **409** dacă nu e stoc |
| inventory | `POST /internal/inventory/reservations/{id}/confirm` | – | 204 |
| inventory | `DELETE /internal/inventory/reservations/{id}` | – | 204; **409** dacă e deja confirmată |
| inventory | `POST /internal/inventory/reservations/{id}/return` | – | 204; produsele vândute revin în stoc (idempotent) |
| payment | `POST /internal/payments` | `{orderId, userId, amount, currency}` | `{paymentId, status: SUCCEEDED/FAILED, failureReason}` |
| payment | `GET /internal/payments/orders/{orderId}` | – | plata comenzii; **404** dacă nu există |
| payment | `POST /internal/payments/{id}/refund` | `{reason}` | plata `REFUNDED` (idempotent) |

Timeout la toate apelurile: 2 s conectare, 5 s răspuns. Dacă plata nu răspunde, `order-service` verifică la `payment-service` dacă a trecut, înainte de a o declara eșuată.

---

## 3. `notification-service`

### 3.1 Structura pachetelor

```
notification-service/src/main/java/com/ecommerce/notificationservice/
├── NotificationServiceApplication.java
├── config/
│   ├── FirebaseProperties.java       firebase.credentials-path, firebase.project-id
│   └── FirebaseConfig.java           bean PushSender: FCM dacă există cheia, altfel dezactivat
├── web/
│   ├── NotificationController.java   /internal/notifications + /api/notifications
│   └── DeviceController.java         /api/notifications/devices
├── service/
│   ├── NotificationService.java      salvare → push → curățare token-uri
│   ├── DeviceService.java            înregistrare / dezînregistrare device
│   ├── PushSender.java               interfață (mock-uită în teste)
│   ├── FcmPushSender.java            FCM sendEachForMulticast
│   └── DisabledPushSender.java       fără cheie Firebase: nu trimite push
├── repository/                       Spring Data JPA
│   ├── NotificationRepository.java
│   └── DeviceTokenRepository.java
├── domain/                           entități JPA Notification, DeviceToken + NotificationType (șabloane text), DeliveryStatus
├── dto/                              SendNotificationRequest, RegisterDeviceRequest, NotificationResponse
└── exception/
```

### 3.2 Fluxul unei notificări

```mermaid
sequenceDiagram
    autonumber
    participant OS as order-service
    participant NS as notification-service
    participant DB as notifications-db
    participant FCM as Firebase Cloud Messaging
    participant C as Client (browser / telefon)

    OS->>NS: POST /internal/notifications {userId, type, data}
    NS->>NS: titlu + text din șablonul NotificationType
    NS->>DB: INSERT notifications (delivery_status = PENDING)
    NS->>DB: SELECT device_tokens WHERE user_id = ...
    alt niciun device
        NS->>DB: delivery_status = NO_DEVICE
    else FCM neconfigurat (fără cheie)
        NS->>DB: delivery_status = PUSH_DISABLED
    else are device-uri
        NS->>FCM: sendEachForMulticast(tokens)
        FCM-->>C: push
        FCM-->>NS: rezultat per token
        NS->>DB: DELETE token-urile UNREGISTERED / INVALID
        NS->>DB: delivery_status = SENT / FAILED
    end
    NS-->>OS: 202 {id}
```

Notificarea e salvată **înainte** de push, deci apare în istoricul din aplicație (clopoțelul) chiar dacă push-ul eșuează sau userul nu a acceptat notificările în browser.

Pentru `order-service` notificările sunt *best-effort*: dacă `notification-service` e căzut, comanda rămâne validă și doar se loghează un warning.

### 3.3 Model de date (`notifications_db`, PostgreSQL)

| `notifications` | | `device_tokens` | |
|---|---|---|---|
| `id` UUID PK | | `token` PK (token-ul FCM) | fără duplicate |
| `user_id` (Firebase UID) | index cu `created_at` | `user_id` | index |
| `type` | `ORDER_CONFIRMED` … `ORDER_DELIVERED` | `platform` | `WEB` / `ANDROID` / `IOS` |
| `title`, `body` | text randat din șablon | `updated_at` | |
| `data` `jsonb` | ex. `{orderId, total}` | | |
| `is_read` | | | |
| `delivery_status` | `PENDING` / `SENT` / `NO_DEVICE` / `PUSH_DISABLED` / `FAILED` | | |
| `created_at` | | | |

Tabelele le creează Hibernate la pornire (`ddl-auto: update`).

### 3.4 API

| Metodă | Cale | Cine | Descriere |
|---|---|---|---|
| POST | `/internal/notifications` | order-service | `{userId, type, data}` → 202 `{id}` |
| GET | `/api/notifications?limit=20` | user | Istoricul notificărilor. |
| GET | `/api/notifications/unread-count` | user | `{unread: n}`, pentru badge. |
| PATCH | `/api/notifications/{id}/read` | user | Marchează ca citită. |
| POST | `/api/notifications/devices` | user | `{token, platform}`, apelat de frontend după login, cu token-ul obținut din `getToken()` al Firebase Messaging. |
| DELETE | `/api/notifications/devices/{token}` | user | La logout. |

### 3.5 Configurare Firebase (doar pentru push)

Cheia Firebase e **opțională**: fără ea serviciul pornește (inclusiv în `docker compose up`), salvează notificările în PostgreSQL și le marchează `PUSH_DISABLED`.

1. Firebase Console → *Project settings* → *Service accounts* → *Generate new private key*.
2. Salvați fișierul ca `secrets/firebase-service-account.json` în rădăcina repo-ului (**nu** se urcă în git; e în `.gitignore`). `docker-compose.yml` montează `./secrets` read-only în container.
3. Rulare din IDE: `FIREBASE_CREDENTIALS_PATH=/cale/catre/firebase-service-account.json` și `FIREBASE_PROJECT_ID=<id-proiect>` în `notification-service/.env`.

În frontend e nevoie de cheia **VAPID** (Cloud Messaging → *Web Push certificates*) și de un `firebase-messaging-sw.js` pentru push în browser. Asta e treaba echipei de frontend, dar fără token înregistrat prin `/devices` nu se trimite niciun push.

---

## 4. Ce mai e de implementat

**order-service**
- [ ] Un job care expiră comenzile `STOCK_RESERVED` mai vechi de N minute și eliberează rezervarea.
- [ ] Reluarea automată a pașilor de stoc eșuați după plată / anulare (acum sunt doar în log, ca erori).
- [ ] Endpoint pentru vânzător: comenzile care conțin produsele lui (pentru încasări).
- [ ] Flyway în loc de `ddl-auto: update`.

**notification-service**
- [ ] Retry programat (`@Scheduled`) pentru notificările `FAILED`.
- [ ] (opțional) Notificări către vânzător la o comandă nouă cu produsele lui.

**Comun / infrastructură**
- [ ] `discovery-server` (Eureka) și apoi `EUREKA_CLIENT_ENABLED=true` + rute `lb://` în gateway.

---

## 5. Rulare

```bash
# Tot ecosistemul, din rădăcina repo-ului
docker compose up -d --build

# Teste unitare + raport coverage (target/site/jacoco/index.html); mvn verify verifică și pragul de 60%
cd order-service && mvn test
cd notification-service && mvn test

# Din IDE: doar bazele, publicate pe localhost:5434 (orders) și localhost:5435 (notifications)
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d orders-db notifications-db
```

Colecția Postman (toate cererile prin gateway, port 8080): [postman/order-notification.postman_collection.json](../postman/order-notification.postman_collection.json).
