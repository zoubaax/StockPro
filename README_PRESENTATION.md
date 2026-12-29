# StockPro — Engineering Presentation Reference

**Repository-derived technical handoff**  
Evidence labels: **VERIFIED** means directly visible in source/configuration; **INFERRED** means a bounded architectural interpretation; **NOT VERIFIED** means this checkout does not establish the fact.

## 1. Executive Technical Summary

StockPro is a warehouse management and logistics application. The repository is a multi-module project with a React single-page interface packaged together with a Jakarta EE 10 REST application as a WildFly WAR, plus separate Spring Boot services for inventory intake/review/alerts, procurement, billing/customs, and notifications. Local Compose configuration also defines PostgreSQL databases, Keycloak, an Artemis broker, a SOAP customs simulator, and MailHog.

The strongest architecture story is an incremental evolution from a transactional warehouse core toward bounded supporting services. The core owns canonical warehouse, stock, reception, order, reservation, picking, packing, and shipment workflows in PostgreSQL. Inventory intake is explicitly asynchronous through JMS/Artemis and persists its own event records; procurement and billing each use separate PostgreSQL databases; notifications uses MongoDB. Keycloak supplies OIDC identity, while the core mediates browser access and server-to-service calls.

Architecture label: **VERIFIED hybrid client-server system with a Jakarta EE modular core and independently deployable service modules**. Calling it a complete microservices architecture would overstate the evidence: the source does define separate services and data stores, but the core remains a broad, tightly integrated transactional application and the checked-in Compose file does not run the core WAR or frontend as containers.

Most presentation-worthy workflows are FEFO stock reservation and FIFO waitlist promotion, receiving and putaway, inventory event queue processing, and customs case billing with retry/circuit-breaker behavior.

## 2. Project Overview

### Purpose and users

StockPro supports warehouse operations from receiving through storage, outbound fulfillment, procurement, billing, and administrative access control. Users represented in role checks and UI include `ADMIN`, `CHEF_ENTREPOT`, `PREPARATEUR`, `ACHETEUR`, `TRANSITAIRE`, `COMPTABLE`, and `CLIENT`. These roles are enforced in the backend; they are not merely UI labels.

### User-facing behavior

A user signs in through Keycloak. The React application loads a role-specific dashboard and presents the workflows allowed to that role. Administrators manage users, clients, warehouses, articles, and audit records. Warehouse staff manage receiving, locations, picking, packing, shipping, counts, anomalies, and temperature alerts. Clients create outbound orders, reserve eligible inventory, track fulfillment, and view invoices. Buyers manage suppliers, offers, replenishment, and purchase orders. Accountants manage recurring charges/invoices and record payment references; customs agents submit customs cases.

### Core business processes

- Warehouse hierarchy and inventory: client → article → lot → stock at a location; locations belong to aisle/zone/warehouse.
- Receiving: arrival notice, optional dock slot, inspection, putaway suggestions, then confirmation creating stock movements.
- Outbound fulfillment: client order draft/review/submit → FEFO reservation or waitlist → picking wave → packing → shipment/departure.
- Procurement: supplier and catalog offers → purchase orders → partial/full delivery records. README says purchase deliveries do not currently post warehouse stock.
- Inventory service: counts/anomalies accepted, queued, persisted, reviewed; cold-zone readings can generate alerts.
- Billing/customs: invoice generation and payments; customs quote via SOAP, retryable pending case, then inclusion in invoice.

### Engineering interests

Transactional stock allocation with locks and optimistic versions; explicit role plus warehouse/client scope checks; stateful EJB order wizard; durable asynchronous inventory intake; distinct persistence boundaries; OIDC service-to-service credentials; audit interception; schema constraints and indexes; FEFO/FIFO semantics; timers and retry/circuit breaker behavior.

## 3. Complete Technology Stack

Versions below are included only where manifests/configuration identify them. A version range or image tag does not prove a production deployment version.

| Technology | Version | Purpose | Where used | Evidence |
|---|---|---|---|---|
| Java | 21 (compiler release) | Backend runtime/language target | Core and Maven services | `backend/pom.xml`; README setup |
| Jakarta EE | 10.0.0 API | REST, CDI, EJB, JPA, Security, JMS | Core WAR | `backend/pom.xml` |
| WildFly | 31+ (README requirement) | Jakarta EE runtime; deployment target | Core WAR | README; `infra/wildfly/*.cli` |
| Hibernate ORM | 6.6.42.Final (test scope in core POM) | JPA provider for tests; README says WildFly supplies production Hibernate | Core tests/runtime integration | `backend/pom.xml`, `persistence.xml` |
| PostgreSQL JDBC | 42.7.15 | Core database driver | Core WAR / staged WildFly driver | `backend/pom.xml` |
| PostgreSQL | 16-alpine image | Core, billing, inventory, procurement stores | Compose | `docker-compose.yml` |
| React / React DOM | ^19.3.1 | UI | `frontend/` | `frontend/package.json` |
| Vite | ^8.4.5 | Frontend development/build | `frontend/` | package manifest, `vite.config.js` |
| Tailwind CSS | ^4.3.5 | UI styling integration | Frontend dependencies | package manifest |
| oxlint | ^1.98.0 | Lint script | Frontend | package manifest (`lint`) |
| Keycloak | 26.6.3 image | OIDC provider and demo realm | Compose, core login, service JWT validation | Compose, realm import, `OidcConfig.java` |
| Spring Boot | 3.5.14 | HTTP services, data/security/config | billing, inventory, procurement, notification | service parent POMs |
| Spring Security OAuth2 Resource Server | Service POM | JWT bearer authentication | inventory/procurement and service security | service POMs/properties |
| Apache Artemis | 2.58.0-alpine | JMS broker for asynchronous inventory event ingestion | Compose, inventory service, core waitlist | Compose; `InventoryIntakeListener`, `WaitlistConsumer` |
| MongoDB | 7 image | Notification persistence | notification service | Compose and service properties |
| SOAP/JAX-WS | POM-defined dependencies | Customs quote boundary/simulator | `douane-soap`, billing customs client | service source/POM |
| Resilience4j | POM-defined dependency | Customs request circuit breaker/retry resilience | billing customs flow | billing source/POM and README |
| Apache PDFBox | 3.0.6 | PDF parsing/generation | core uploads/shipping and billing PDF | POMs/source |
| ZXing | 3.5.3 | Barcode/QR functionality where used | Core | `backend/pom.xml` |
| JUnit Jupiter | 5.13.2 | Unit/integration test framework | core and service tests | POMs |
| Testcontainers PostgreSQL | 2.0.5 | Disposable PostgreSQL integration testing | core integration tests | `backend/pom.xml`, `PostgreSqlIT` |
| Docker Compose | Compose file | Local infrastructure orchestration | root | `docker-compose.yml` |
| MailHog | 1.0.1 image | Local SMTP capture | Compose, dock reminders | Compose/README |
| Maven Wrapper | wrapper scripts present | Reproducible Maven invocation | backend | `backend/mvnw` |
| Python | 3.10+ per README | Bootstrap and demo/integration scripts | `infra/keycloak` | README, scripts |
| GitHub Actions/other CI | Not verified | No pipeline definition found in repository file inventory | — | No `.github/workflows` or equivalent identified |
| Metrics/tracing platform | Not verified | No external observability stack evidenced | — | health endpoints only in properties |

**Production versus development:** React, Jakarta EE APIs, persistence and service libraries are application dependencies. Docker images and CLI scripts define local/demo infrastructure. Compose binds published ports to loopback, which supports local development; it is not evidence of production topology. Maven core build runs `npm run build`, stages the PostgreSQL driver, and embeds `frontend/dist` into `stockpro.war`.

## 4. Global Software Architecture

### Style and boundaries

- **VERIFIED:** Browser SPA and REST server; core split into domain-oriented Java packages (catalog, receiving, orders, billing, security, etc.).
- **VERIFIED:** Separate Spring applications and databases for inventory, procurement, billing; notification app plus MongoDB. `douane-soap` is a separate SOAP endpoint.
- **VERIFIED:** Core-to-service calls are server-side HTTP clients. Core-to-billing has a status client; service-to-service OIDC credentials are described in README and configured in Keycloak scripts. Inventory core facade forwards events to inventory API; inventory intake listener handles broker messages.
- **INFERRED:** This is a hybrid modular monolith plus service architecture, with service boundaries at distinct operational/data concerns. It is not fully event-driven: most browser and service interactions are synchronous HTTP; JMS is used for selected asynchronous workflows.
- **NOT VERIFIED:** Production deployment, public DNS, TLS termination, load balancer, cluster size, and service discovery.

### Runtime and data flow

`frontend` is built as static assets and embedded into the WAR. WildFly serves the SPA and `/api/v1` REST resources under `/stockpro`; session-based OIDC authentication is used for browser traffic. The core accesses its PostgreSQL datasource through JPA. Core features call independent services for inventory, procurement, billing, and notification operations. Inventory intake acknowledges after durable JMS enqueue; listener processing writes to the inventory database. A core `inventory_history` table is a separate read projection, with deduplication by upstream event UUID.

### Diagram: global / C4 system context

```mermaid
flowchart LR
  User[Warehouse, client, buyer, finance and admin users]
  Browser[Browser: React SPA]
  Core[StockPro core: WildFly WAR]
  KC[Keycloak OIDC]
  CoreDB[(Core PostgreSQL)]
  Inv[Inventory service]
  InvDB[(Inventory PostgreSQL)]
  Broker[(Artemis JMS)]
  Proc[Procurement service]
  ProcDB[(Procurement PostgreSQL)]
  Bill[Billing service]
  BillDB[(Billing PostgreSQL)]
  Soap[Customs SOAP simulator]
  Notify[Notification service]
  Mongo[(Notification MongoDB)]
  User --> Browser --> Core
  Browser -. login/session .-> KC
  Core -. OIDC/service token .-> KC
  Core --> CoreDB
  Core --> Inv
  Inv --> Broker --> Inv
  Inv --> InvDB
  Core --> Proc --> ProcDB
  Core --> Bill --> BillDB
  Bill --> Soap
  Core --> Notify --> Mongo
```

**Explanation:** users interact with the core-served SPA; Keycloak is the identity provider. Core PostgreSQL remains canonical for warehouse workflow state. Independent services own their listed data stores. Inventory queue separates acceptance from persistence. SOAP customs is an external protocol boundary represented locally by a simulator. **Slide:** system context and trust/data boundaries.

### Diagram: C4 container / high-level topology

```mermaid
flowchart TB
  subgraph Local_or_deployment_runtime[Runtime components (deployment environment not verified)]
    subgraph WildFly[WildFly deployment]
      SPA[React static bundle]
      API[Jakarta EE REST / EJB / JPA]
    end
    Keycloak[Keycloak]
    CoreDB[(Core PostgreSQL)]
    Inventory[Spring Boot inventory :8093]
    InvDB[(Inventory PostgreSQL)]
    Artemis[(Artemis :61616)]
    Procurement[Spring Boot procurement :8092]
    ProcDB[(Procurement PostgreSQL)]
    Billing[Spring Boot billing :8094]
    BillDB[(Billing PostgreSQL)]
    SOAP[Customs SOAP :8085]
    Notification[Spring Boot notification :8095]
    Mongo[(MongoDB)]
  end
  Browser[Browser] --> SPA --> API
  API <--> Keycloak
  API --> CoreDB
  API --> Inventory
  Inventory --> Artemis
  Artemis --> Inventory
  Inventory --> InvDB
  API --> Procurement --> ProcDB
  API --> Billing --> BillDB
  Billing --> SOAP
  API --> Notification --> Mongo
```

**Significance:** the WAR bundles presentation assets and core API, while service processes own separate stores. Dashed deployment packaging is absent: Compose defines service components but not WildFly or a frontend container. Service ports shown are configured local defaults. **Slide:** container architecture.

### Component communication

Browser → same-origin HTTP/JSON to `/api/v1`; cookie-backed session with CSRF-style mutation header. Core → PostgreSQL via JPA. Core → services via HTTP and bearer tokens where configured. Inventory API → JMS queue → inventory listener → own PostgreSQL. Billing → SOAP customs endpoint. Core JMS waitlist consumer responds to stock-available messages inside WildFly. No WebSocket/SSE implementation was identified.

## 5. Frontend Architecture

React 19 SPA under `frontend/src`; Vite 8 build. One `App.jsx` composes dashboard/role workflows, with feature directories for admin, billing, catalog, inventory, notifications, orders, procurement, and receiving. Routing is largely application-controlled component selection rather than evidence of a dedicated routing library. `session.js`, `useSession.js`, and `roles.js` manage identity/role-aware UI. API helper in `catalog/api.js` uses same-origin fetch, `credentials: 'same-origin'`, `cache: 'no-store'`, rejects redirects, and sets `X-StockPro-Request: 1` for mutations. No Redux/Zustand dependency appears; local React state/hooks are the visible pattern. Forms are implemented in feature components; no dedicated form/validation framework dependency is present.

### Component diagram

```mermaid
flowchart TD
  Main[main.jsx] --> App[App.jsx]
  App --> Session[session.js / useSession.js / roles.js]
  App --> Dashboard[DashboardChart.jsx]
  App --> Catalog[catalog: Articles, Controls, Locations]
  App --> Receive[receiving: Receptions, Inspection, DockSchedule]
  App --> Orders[orders: OrderWizard, Orders, Reservation, Waves, Packing, Shipments]
  App --> Inventory[inventory: Intake, AnomalyReview, Alerts]
  App --> Procurement[Suppliers, PurchaseOrders, Replenishment]
  App --> Billing[Billing.jsx]
  App --> Admin[Administration, Delegations, AuditLog]
  App --> Notifications[Notifications.jsx]
  Catalog --> API[fetch API helper]
  Receive --> API
  Orders --> API
  Inventory --> API
  Procurement --> API
  Billing --> API
  Admin --> API
  Notifications --> API
  API --> REST[/api/v1 same-origin]
```

### Real interaction trace: client order

User starts order → `orders/OrderWizard.jsx` and other order views update local component state → fetch `/api/v1/orders/...` using same-origin session and mutation header → `OrderResource`/`OrderWizard`/`OrderService` enforce client ownership and validate draft → JPA transaction persists order → JSON response updates order view. Exact UI state placement varies by feature; no global state container is evidenced. Server-side stateful wizard keeps draft per HTTP session and review token invalidates older reviewed selections.

Performance: production bundle built by Vite; no repository evidence for code splitting, service worker, CDN, or client cache. API responses apply no-store in core filter.

## 6. Backend Architecture

### Core application

`StockProApplication` sets JAX-RS base `/api/v1`. Resources map HTTP operations and delegate to CDI/EJB services. Business services typically use `@Stateless`, `@RolesAllowed`, JPA `EntityManager`, and transactions; some flows use stateful session beans, scheduled EJBs, JMS message-driven beans, and interceptors. PostgreSQL is accessed through `java:jboss/datasources/StockProDS`; Flyway is not evidenced. SQL migrations `V1`–`V14` are checked in and local bootstrap scripts apply them; README explicitly says demo scripts are not general schema upgrades.

### Core request lifecycle

```mermaid
sequenceDiagram
  actor U as User
  participant B as React browser
  participant W as WildFly / Jakarta Security
  participant F as ApiSecurityFilter
  participant R as JAX-RS Resource
  participant S as EJB/CDI service
  participant DB as Core PostgreSQL
  U->>B: action
  B->>W: same-origin HTTP + session cookie
  W->>F: authenticated request
  F->>F: require principal; mutation requires X-StockPro-Request
  F->>R: route /api/v1 resource
  R->>S: delegate
  S->>S: role and scope checks; transaction
  S->>DB: JPA / SQL
  DB-->>S: entities/result
  S-->>R: result
  R-->>B: JSON / PDF / status
  B-->>U: update screen
```

### Backend diagram

```mermaid
flowchart LR
  HTTP[HTTP request] --> Auth[Jakarta Security OIDC session]
  Auth --> Filter[ApiSecurityFilter]
  Filter --> REST[JAX-RS resources]
  REST --> EJB[CDI / EJB business services]
  EJB --> JPA[JPA EntityManager]
  JPA --> PG[(Core PostgreSQL)]
  EJB --> HTTPClients[Billing / inventory / procurement / notification clients]
  EJB --> JMS[JMS queue and MDB consumers]
  EJB --> Timer[Scheduled EJB timers]
  EJB --> Audit[Audit interceptor]
  Audit --> PG
```

Patterns actually evidenced: resource/service separation, stateless transactional services, stateful session order wizard, optimistic version fields, pessimistic row locks, interceptor-based audit, message-driven consumers, scheduled timer, planner/policy classes (e.g. `FefoPlanner`, `PutawayPlanner`, `WithinTolerance`). Avoid claiming formal Clean/Hexagonal architecture; no explicit ports-and-adapters structure is established.

### Independent Spring services

- **Inventory:** controllers + Spring Security JWT resource server + JDBC/JPA + Artemis listener; own PostgreSQL. Intake event UUID makes writes idempotent. `spring.jms.listener.session-transacted=true`, persistent delivery mode.
- **Procurement:** Spring Boot REST controllers, validation, JDBC-backed service code, own PostgreSQL; issuer and audience `procurement-svc`, core client role described in README. Catalog offers, supplier, purchase-order and delivery history.
- **Billing:** Spring Boot HTTP service, PostgreSQL, OIDC JWT validation using JWK URI/accepted issuers, PDF generation, scheduled monthly invoice job; SOAP customs integration and resilience handling.
- **Notification:** Spring Boot + MongoDB and JWT validation settings; separate service. **NOT VERIFIED:** feature is present/configured but README says physical sensor/push delivery integration remains future work; service interaction coverage should be validated before claiming full user notification flow.
- **Customs SOAP:** small standalone service exposing a WSDL and demo tariff quote; README marks schedule simulated.

## 7. Database Architecture

### Stores and migration strategy

Core PostgreSQL 16 local container (`stockpro_core`, port 5433) is accessed through JPA. SQL migration files V1–V14 evolve the schema. Separate PostgreSQL databases exist for inventory (5435), procurement (5434), billing (5436); notification uses MongoDB 7. Each service initializes its schema with SQL initialization on startup (`spring.sql.init.mode=always`); core migrations are run by local demo scripts. No unified migration orchestrator is verified.

### Principal core entities

`client`, `contrat_client`, `utilisateur` (Keycloak subject link), `affectation_entrepot`, `delegation_entrepot`; `article`, `famille_article`, `lot`; `entrepot`, `zone`, `allee`, `emplacement`, `stock`, `mouvement_stock`, `document_article`; `reception`, `ligne_reception`; `commande_sortie`, `ligne_commande`, `reservation`, `vague`, `colis`, `contenu_colis`, `expedition`; `solde_client`; `inventory_history`; `audit_log`.

### Logical ERD (core, principal relationships)

```mermaid
erDiagram
  CLIENT ||--o{ ARTICLE : owns
  CLIENT ||--o{ CONTRAT_CLIENT : has
  CLIENT ||--o{ UTILISATEUR : linked_account
  UTILISATEUR ||--o{ AFFECTATION_ENTREPOT : assigned
  ENTREPOT ||--o{ AFFECTATION_ENTREPOT : grants
  ENTREPOT ||--o{ ZONE : contains
  ZONE ||--o{ ALLEE : contains
  ALLEE ||--o{ EMPLACEMENT : contains
  ENTREPOT ||--o{ EMPLACEMENT : scopes
  ARTICLE ||--o{ LOT : divided_into
  FAMILLE_ARTICLE ||--o{ ARTICLE : classifies
  LOT ||--o{ STOCK : held_as
  EMPLACEMENT ||--o{ STOCK : stores
  LOT ||--o{ MOUVEMENT_STOCK : movement_history
  ARTICLE ||--o{ DOCUMENT_ARTICLE : has
  ENTREPOT ||--o{ RECEPTION : receives
  CLIENT ||--o{ RECEPTION : for_client
  RECEPTION ||--o{ LIGNE_RECEPTION : contains
  LOT ||--o{ LIGNE_RECEPTION : expected_lot
  CLIENT ||--o{ COMMANDE_SORTIE : places
  ENTREPOT ||--o{ COMMANDE_SORTIE : fulfills
  UTILISATEUR ||--o{ COMMANDE_SORTIE : created_by
  COMMANDE_SORTIE ||--o{ LIGNE_COMMANDE : contains
  ARTICLE ||--o{ LIGNE_COMMANDE : requested
  LIGNE_COMMANDE ||--o{ RESERVATION : allocated
  STOCK ||--o{ RESERVATION : reserves
  ENTREPOT ||--o{ VAGUE : groups
  UTILISATEUR ||--o{ VAGUE : picker
  VAGUE o|--o{ COMMANDE_SORTIE : picks
  COMMANDE_SORTIE ||--o{ COLIS : packs
  COLIS ||--o{ CONTENU_COLIS : contains
  COMMANDE_SORTIE ||--o| EXPEDITION : ships
  UTILISATEUR ||--o{ DELEGATION_ENTREPOT : delegates
  ENTREPOT ||--o{ DELEGATION_ENTREPOT : delegated_scope
  LOT ||--o{ INVENTORY_HISTORY : projected_events
```

This is a logical summary, not a substitute for SQL: some foreign-key direction/cardinality is simplified. Service-owned schemas are separate and do not have foreign keys into core databases; IDs are carried as scalar identifiers across boundaries.

### Service data highlights

- Billing: `recurring_charge`, `invoice`, `invoice_line`, `payment`, `customs_case`; unique client/period prevents duplicate invoice periods; payment amounts constrained not to exceed invoice total through invoice paid amount check.
- Inventory: `cycle_count`, `inventory_anomaly`, `anomaly_transition`, `cold_zone_threshold`, `temperature_reading`, `inventory_alert`; unique event UUIDs support idempotency and alert source uniqueness.
- Procurement: `supplier`, `catalog_offer`, `purchase_order`, `purchase_order_line`, `purchase_delivery`, `purchase_delivery_line`; constraints enforce quantities/currency/status consistency.

Core multi-tenancy is not a separate schema-per-tenant design. **VERIFIED:** client and warehouse scope is enforced in application queries and assignments; row-level security is not evidenced. Service databases hold client/warehouse identifiers but no cross-store FK. Avoid describing this as database-enforced tenant isolation.

## 8. Authentication & Security

### Authentication

Core uses Jakarta Security OpenID Connect (`OidcConfig`) configured from environment variables, authorization code callback `/Callback`, session use, nonce, caller name from `sub`, groups from `groups`. Login/logout servlets exist. Core session auth is distinct from bearer token validation on Spring services. Services validate JWT issuer/signature using Keycloak JWK configuration; procurement also requires audience and `catalog.manage` client role according to README. Core obtains service credentials server-side; technical token is not sent to browser.

### Authorization and scoping

Core services use `@RolesAllowed`; `AccessService` derives current profile, linked client, warehouse assignments, and roles. Resource/service checks enforce object ownership and scope. Example: order query filters order by both ID and caller client ID; warehouse delegation affects access only for active, unexpired grants. ADMIN routes administer accounts and assignments. Procurement route restricted to `ACHETEUR`. Inventory review routes limit role and warehouse scope. Authentication role alone is not the only check.

```mermaid
flowchart TD
  Token[Keycloak identity / groups] --> Session[Core Jakarta Security session]
  Session --> Principal[subject and roles]
  Principal --> Role{Allowed role?}
  Role -- no --> Deny[403 / access denied]
  Role -- yes --> Scope[Resolve linked client / warehouse assignment / delegation]
  Scope --> Ownership{Object within scope?}
  Ownership -- no --> Deny
  Ownership -- yes --> Action[Execute authorized operation]
  ServiceCall[Core service call] --> ClientCred[Server-side client credentials token]
  ClientCred --> JWT[Service verifies issuer, signature, audience/client role]
  JWT --> ServiceAction[Service operation]
```

### Security sequence

```mermaid
sequenceDiagram
  actor User
  participant Browser
  participant Core as WildFly core
  participant KC as Keycloak
  participant Service as Spring service
  User->>Browser: choose sign in
  Browser->>Core: GET /login
  Core->>KC: OIDC authorization redirect
  KC-->>Core: callback with authorization response
  Core->>KC: validate/token exchange (Jakarta Security)
  Core-->>Browser: authenticated session cookie
  Browser->>Core: same-origin API + session
  Core->>Core: role, client/warehouse scope, mutation header
  Core->>KC: server-side client credentials when calling service
  KC-->>Core: service access token
  Core->>Service: HTTP bearer token
  Service->>KC: fetch/validate signing keys (configured JWK)
  Service->>Service: validate claims and role
```

### Verified controls and gaps

**Implemented:** OIDC session, nonce; role checks; data scope checks; mutation header and no cross-origin design; no-store responses; environment-based secret configuration; input validation in many DTO/controller paths; SQL constraints; audit records and append-only DB trigger; upload MIME/extension/size/content parsing checks; optimistic/pessimistic concurrency controls; service JWT checks.

**Not evidenced / do not claim:** rate limiting, WAF, security headers suite, TLS configuration, password hashing implementation (delegated to Keycloak), centralized secret vault, encryption-at-rest policy, vulnerability scans, SAST/DAST, backup/restore test, database row-level security, formal threat model. Local demo realm policy is described in README but is not an application guarantee.

## 9. API Architecture

Core API is REST over HTTP, JSON with some PDF and CSV responses. Base path `/api/v1`; no version negotiation beyond path segment. Core filter returns `401` unauthenticated and `403` for missing mutation header/authorization; business services explicitly use `409` for stale/invalid workflow state and shortages. Spring services expose REST and actuator health. Procurement/billing/inventory endpoint security is role/claim driven. No GraphQL, WebSocket, or SSE evidence.

| Method | Endpoint (relative to `/api/v1`) | Purpose | Authentication | Handler/evidence |
|---|---|---|---|---|
| GET | `me`, `me/dashboard`, `me/dashboard/activity` | Identity/dashboard | Session | `IdentityResource` |
| GET/POST/PUT | `articles`, `articles/{id}`, `articles/{id}/lots`, `articles/{id}/archive`, `articles/{id}/history` | Catalog/lots/history | Session + role/scope | `ArticleResource` |
| GET/POST/PUT | `warehouses`, `warehouses/{id}/locations`, zones/aisles/locations | Warehouse layout | Session + scope | `WarehouseResource` |
| GET/POST/PUT | `receptions`, `receptions/{id}/suggestions`, `.../confirm`, `.../dock` | Receiving and putaway | Session + role/scope | `ReceptionResource` |
| GET/POST | `orders`, `orders/context`, `orders/products`, `orders/selection`, `orders/review`, `orders/discard` | Client order wizard | CLIENT session | `OrderResource`, `OrderWizard` |
| POST | `orders/{id}/reserve`, `/waitlist`, `/validate`, `/cancel` | Reservation lifecycle | Owning CLIENT | `OrderResource`, `ReservationService` |
| GET/POST | `waves`, `waves/options`, `waves/{id}/picks/{reservation}` | Picking wave | Warehouse roles | `PickingResource` |
| GET/POST | `packing`, `packing/{order}`, parcel release | Packing and checks | Warehouse roles | `PackingResource` |
| GET/POST | `shipments`, `shipments/ready`, `shipments/{order}/depart`; GET PDFs | Shipping | Warehouse/client roles | `ShippingResource` |
| GET/POST | `inventory/counts`, `inventory/anomalies`, `inventory/temperatures`; GET alerts/review, PUT threshold | Inventory intake/review/alerts | Warehouse roles; manager for transitions/config | `InventoryResource` (core facade) |
| GET/POST/PUT | `procurement/suppliers`, offers, `purchase-orders`, deliveries | Procurement facade | ACHETEUR | `ProcurementResource` |
| GET/POST/PATCH | `billing/invoices`, invoice PDF, charges, payments, customs cases | Billing facade | role-dependent | `BillingResource` |
| GET/PATCH | `notifications`, `notifications/{id}/read` | Notifications | Session | `NotificationResource` |
| GET | `admin/audit`, `/export` | Audit search/export | ADMIN | `AuditResource` |
| GET/POST/PUT | `admin/users`, clients, warehouses | Administration | ADMIN | `AdminResource` |
| GET/POST/DELETE | `delegations`, `delegations/eligible`, `delegations/{id}` | Temporary access delegation | ADMIN/CHEF_ENTREPOT per operation | `DelegationResource` |

The table summarizes route families, not a full OpenAPI contract. Exact request/response DTOs and some methods are defined in source files cited above.

## 10. Core Application Workflows

### A. FEFO reservation and FIFO waiting list

Client submits order; core checks caller-owned client and order state. `ReservationService` locks client/order, `Waitlist`/`FefoPlanner` choose eligible stock by expiry (FEFO), excluding expired, blocked, or customs-hold lots. All lines reserve together or no balances change. If insufficient, client can join waitlist. Stock availability changes trigger JMS notification; MDB promotes eligible queued orders by client/warehouse/article priority. Direct reservation expires after 24 hours via persistent-false scheduled EJB polling every minute; waitlist promotion has shorter 4-hour validation window per README. Reservation history remains associated to stock; physical quantity is not reduced at reservation time.

```mermaid
sequenceDiagram
  actor Client
  participant UI as React Orders
  participant Core as OrderResource / ReservationService
  participant DB as Core PostgreSQL
  participant JMS as WildFly JMS
  participant Consumer as WaitlistConsumer
  Client->>UI: Reserve submitted order
  UI->>Core: POST /orders/{id}/reserve
  Core->>DB: lock client/order; load eligible stock
  Core->>Core: FEFO plan across all order lines
  alt Full plan exists
    Core->>DB: persist reservation allocations and expiry
    Core-->>UI: reserved order and lot allocations
  else Shortage
    Core-->>UI: unavailable / 409 or false
    Client->>UI: Join waitlist
    UI->>Core: POST /orders/{id}/waitlist
    Core->>DB: persist FIFO waitlist state
  end
  Note over DB,JMS: receipt, cancellation or expiry makes stock available
  DB->>JMS: StockAvailable(clientId, warehouseId)
  JMS->>Consumer: deliver message
  Consumer->>DB: promote eligible waiting order(s)
  Consumer-->>DB: allocate FEFO stock, set 4-hour deadline
```

### B. Receiving and putaway

Admin records arrival notice with warehouse/client/operator and expected lines. Warehouse user inspects received/rejected quantities and reasons. `PutawayPlanner` suggests valid locations based on constraints/capacity; confirmation validates versions and persists receipt and stock movements transactionally. DB uniqueness protects duplicate receipt movement. Dock booking/reminders are separate scheduling behavior and rely on configured SMTP (MailHog locally).

```mermaid
sequenceDiagram
  actor Staff as Admin / warehouse staff
  participant UI as React Receptions
  participant API as ReceptionResource
  participant Service as ReceptionService / PutawayPlanner
  participant DB as Core PostgreSQL
  Staff->>UI: Announce expected receipt
  UI->>API: POST /receptions
  API->>Service: validate role, warehouse and notice
  Service->>DB: persist reception and lines
  DB-->>UI: reception ID
  Staff->>UI: Record inspection quantities and rejection reasons
  UI->>API: POST /receptions/{id}/suggestions
  API->>Service: inspect and plan putaway
  Service->>DB: read stock/location capacity and constraints
  Service-->>UI: proposed locations
  Staff->>UI: Confirm receipt
  UI->>API: POST /receptions/{id}/confirm
  API->>Service: validate state/version and placement
  Service->>DB: transactionally persist receipt, movements and stock
  DB-->>UI: completed receipt
```

### C. Inventory intake and anomaly review

Core authenticates/scope-checks count/anomaly input and obtains expected values from core stock. Core service forwards with server credentials to Inventory API; API queues durable event to Artemis and returns acknowledgement. Listener in inventory service stores event by UUID idempotently. Inventory service handles alerts and anomaly transitions with required note, actor/time history, and version checking. Core `inventory_history` projection exists for article timelines; complete synchronization path should be confirmed against `InventoryIntakeListener` and deployment config before describing projection refresh as guaranteed.

```mermaid
sequenceDiagram
  actor Staff as Warehouse staff
  participant UI as React Inventory
  participant Core as InventoryResource / InventoryIntake
  participant API as Inventory service
  participant MQ as Artemis inventory.intake
  participant Listener as InventoryIntakeListener
  participant DB as Inventory PostgreSQL
  Staff->>UI: Submit cycle count or anomaly
  UI->>Core: POST /inventory/counts or /anomalies
  Core->>Core: authorize role and warehouse scope; derive expected quantity
  Core->>API: authenticated service request
  API->>MQ: enqueue persistent event
  API-->>Core: accepted event ID
  Core-->>UI: acknowledgement
  MQ->>Listener: deliver envelope
  Listener->>DB: insert by event UUID (duplicate ignored)
  alt Critical cycle count variance
    Listener->>DB: insert unique inventory alert
  end
  Staff->>UI: Review anomaly / alert
  UI->>API: GET anomaly / alerts or POST transition
  API->>DB: scoped query / versioned transition with note
  DB-->>UI: current state and history
```

### D. Customs and invoicing

Transitaire submits customs case through core billing facade → billing service records case and calls SOAP quote service → successful quote stored and included in invoice generation; SOAP failure leaves case `EN_ATTENTE_DOUANE` for retry, with Resilience4j circuit breaker. Customs simulator marks schedule as simulated. Billing exposes invoice PDF; payment is a recorded amount/reference, not payment processor integration. Billing status is refreshed by core before preparing/submitting an outbound order according to README, while migration `solde_client` is a local projection.

## 11. DevOps & Infrastructure

### Verified local topology

Compose defines local databases, Keycloak, Artemis, SOAP customs, billing, notification and support services. Core WildFly and React are started/deployed separately as documented (IntelliJ/WildFly). Ports are bound to `127.0.0.1`; volumes persist database/broker/Keycloak data. Dockerfiles exist for billing, customs, notification; Compose builds these. No Dockerfile is listed for core, inventory or procurement. No Kubernetes, Terraform, cloud hosting, DNS, CDN, reverse proxy, or external registry evidence.

```mermaid
flowchart LR
  Browser[Browser] -->|localhost:8080/stockpro| WildFly[WildFly + embedded SPA WAR]
  WildFly --> CoreDB[(PostgreSQL :5433)]
  WildFly --> KC[Keycloak :8180]
  WildFly --> Procurement[procurement :8092] --> ProcDB[(PostgreSQL :5434)]
  WildFly --> Inventory[inventory :8093] --> InvDB[(PostgreSQL :5435)]
  Inventory --> Artemis[(Artemis :61616)]
  WildFly --> Billing[billing :8094] --> BillDB[(PostgreSQL :5436)]
  Billing --> SOAP[SOAP customs :8085]
  WildFly --> Notification[notification :8095] --> Mongo[(MongoDB :27017)]
  WildFly -. configured SMTP .-> Mailhog[MailHog :1025 / UI :8025]
```

**Traffic:** In documented local setup, browser reaches WildFly directly; service-to-service calls occur from the core or billing service. There is no evidenced production ingress chain. Health checks exist for Compose databases/Keycloak and Spring actuator health endpoints. Backups, replication, autoscaling and production availability targets are not documented.

## 12. CI/CD Pipeline

No CI pipeline configuration was found in the repository inventory. Therefore no verified source-control trigger, automated build/test stages, security scans, artifact registry, deployment, approvals, smoke test, promotion, or rollback mechanism can be reported.

Verified local build path: run `npm ci` in frontend; core Maven `verify` invokes frontend `npm run build` in `prepare-package`, copies PostgreSQL JDBC dependency to `target/drivers`, and packages frontend assets into `backend/target/stockpro.war`. Maven Failsafe hooks integration tests during verify. Service POMs provide independent builds. Deployment is documented as manually configuring WildFly and deploying the WAR; Spring services run/build separately.

```mermaid
flowchart LR
  Source[Developer checkout] --> NPM[npm ci / npm run build]
  Source --> Maven[backend ./mvnw verify]
  Maven --> Failsafe[Unit + configured integration test phases]
  Maven --> WAR[stockpro.war + staged JDBC driver]
  WAR --> Manual[Manual WildFly deployment described in README]
  Source --> ServiceBuild[Independent Spring service builds]
  ServiceBuild --> LocalCompose[Local Compose builds selected Dockerfiles]
  NoCI[No checked-in CI workflow / automated release pipeline verified]
```

Do not present this as CI/CD; it is a documented local build/deployment workflow.

## 13. Testing & Quality Assurance

Tests present include core JUnit unit tests (`DocumentContentTest`, `ShippingPdfTest`, `PackingTest`, `DockSlotTest`, `PutawayPlannerTest`, `WaitlistChecks`), core integration tests `DomainIT` and `PostgreSqlIT` (Testcontainers dependency), plus procurement `CatalogAccessTest`. README references Python disposable-deployment checks for catalog, orders, reservations, receiving, procurement, login, packing, shipping, etc.; those scripts exercise real services and can write data. `infra/keycloak/check-*.py` is a demo verification suite, not proof of CI integration. Tests are concentrated in domain logic and PostgreSQL-backed flows. No coverage report, actual pass count, performance/security test harness, or CI integration is verified. Frontend has an oxlint script but no test script or frontend test framework in package manifest.

```mermaid
flowchart TB
  Tests[Quality checks in repository]
  Tests --> Unit[JUnit unit tests: planners, PDF/document, packing]
  Tests --> DBIT[Core integration tests: PostgreSQL / Testcontainers]
  Tests --> Proc[Procurement CatalogAccessTest]
  Tests --> Demo[Python disposable deployment checks]
  Tests --> Lint[Frontend oxlint command]
  Unit --> NotCI[No checked-in CI orchestration verified]
  DBIT --> NotCI
  Proc --> NotCI
  Demo --> NotCI
  Lint --> NotCI
```

## 14. Performance & Scalability

Verified mechanisms include targeted indexes for lot FEFO ordering, stock location lookup, order history/expiry/waitlist, warehouse assignment, receiving schedule, inventory alert/event history, and service queries. Pagination is visible in several list APIs. Order reservation uses lock-based concurrency and all-or-nothing planning; entity versions protect stale updates. Inventory service uses asynchronous durable broker ingestion. Health endpoints are configured for Spring services; core Compose DB and Keycloak health checks exist.

No cache, load test, benchmark, horizontal autoscaling, load balancer, retry policy for all HTTP calls, global rate limit, production pool sizing, or SLA is verified. Billing customs retry/circuit breaker is specific to that integration; it is not a global resilience layer. Scalability claims should be framed as design affordances, not measured outcomes.

## 15. Engineering Decisions & Trade-offs

1. **Jakarta EE core with WildFly.** Context: preserve transactional enterprise workflows and container-managed security/transactions. Implementation: JAX-RS, EJB, CDI, JPA, Jakarta Security in one WAR. Advantages: integrated transaction/security runtime, cohesive core workflows. Trade-offs: broad core deployment unit and application-server operational dependency. Alternatives: Spring modular monolith or finer service decomposition. Evidence: backend POM, package structure, `StockProApplication`, EJB services. Explicit rationale is not documented; benefits/trade-offs are architectural interpretation.
2. **Separate service stores.** Context: isolate inventory events, purchasing, billing, notifications. Implementation: distinct DB configs and Compose services. Advantages: independent schema ownership and runtime components. Trade-offs: cross-service consistency and operational complexity; scalar IDs and HTTP coordination. Evidence: service properties/schemas, Compose. Rationale inferred.
3. **FEFO allocation + FIFO waitlist.** Context: perishable stock and shortages. Implementation: planner, transaction locks, JMS-triggered promotion, expiry timer. Advantages: expiry-aware allocation and deterministic queueing. Trade-offs: lock contention, operational complexity, timed holds. Evidence: `FefoPlanner`, `ReservationService`, `Waitlist`, `WaitlistConsumer`, `ReservationTimer`, migrations V6/V7.
4. **OIDC session for browser, bearer tokens for service APIs.** Context: human login and server-to-server authorization. Implementation: Jakarta Security session plus service JWT/JWK validation. Advantages: central identity and no technical token in browser. Trade-offs: Keycloak dependency/configuration and issuer/audience synchronization. Evidence: `OidcConfig`, security service properties, README.
5. **Inventory intake via broker.** Context: decouple acknowledgement from event persistence. Implementation: durable JMS delivery and transactional listener. Advantages: asynchronous boundary and duplicate-resistant UUID records. Trade-offs: eventual consistency and broker operations. Evidence: inventory properties, Compose Artemis, listener. README explicitly explains this approach.
6. **SQL checks and versions.** Context: protect invariants and concurrent updates. Implementation: DB `CHECK`/unique/FK constraints plus version columns and locking. Advantages: durable integrity independent of UI. Trade-offs: constraints and application rules must evolve together. Evidence: migrations and schemas.

## 16. Technical Challenges & Solutions

- **Scarce/expiring stock:** FEFO plans every order line and locks/allocates atomically; shortage produces no partial hold. Timers release expired reservations; JMS promotes queued orders. Evidence: `ReservationService`, `Waitlist`, `ReservationRelease`, `ReservationTimer`, migrations V6/V7. Result is behavior encoded in source; no throughput result measured.
- **Warehouse/client isolation:** subject-to-profile mapping and assignment/delegation checks scope operations; client order lookup includes client ID. Evidence: `AccessService`, `AdminResource`, `DelegationService`, order service. No DB RLS evidence.
- **Inventory event ingestion:** core forwards validated events, inventory queues them and listener stores idempotently by UUID. Evidence: `InventoryResource`, `InventoryIntakeListener`, inventory schema/properties, Compose. Broker failure policy/retry exhaustion behavior is not fully described here.
- **Customs dependency failure:** pending customs state and Resilience4j circuit breaker/retry allow delayed processing; local SOAP schedule is explicitly simulated. Evidence: billing `CustomsDutyPort`, service, schema and README. Not a real customs integration.
- **File upload safety:** content/extension matching, supported PDF/JPEG/PNG, size/pixel limits, parsing, generated storage key outside web root. Evidence: `DocumentContent`, `DocumentService`, README.
- **Auditable administration:** interceptor records successful core business service calls; audit table has append-only trigger per README and migration. Evidence: `AuditInterceptor`, `AuditEntry`, `V13__audit_log.sql`.

## 17. Complete Mermaid Diagram Collection

This section consolidates diagram inventory; full source for global/C4, frontend, backend/request lifecycle, ERD, auth, workflows, infrastructure, CI and testing appears in Sections 4–13. Suggested slide mapping:

| Diagram | Location above | Purpose | Slide |
|---|---|---|---|
| Global system/C4 context | §4 | Actors and external systems | 2–3 |
| C4 containers | §4 | Runtime/application boundaries | 4 |
| Frontend components | §5 | UI feature organization and API edge | 5 |
| Backend architecture | §6 | Resource/service/data/runtime layers | 6 |
| Request lifecycle sequence | §6 | Browser-to-database request path | 7 |
| Logical ERD | §7 | Core data model | 8 |
| Auth sequence | §8 | OIDC and downstream token flow | 9 |
| Authorization workflow | §8 | Role and scope boundaries | 9 |
| FEFO/waitlist sequence | §10 | High-value business concurrency story | 10 |
| Receiving sequence | §10 (narrative) | Inspection to stock movement | 11 |
| Inventory event flow | §10 (narrative) | Queue decoupling and review | 12 |
| Infrastructure topology | §11 | Verified local services and stores | 13 |
| CI/local build path | §12 | Build evidence and absent automation | 14 |
| Testing architecture | §13 | Existing quality layers | 15 |

A standalone deployment workflow diagram is intentionally represented in §12; it is manual/local only because automated deployment is not evidenced. Do not draw production cloud services into these diagrams.

## 18. Presentation Designer Handoff

### A. Main engineering story

A warehouse core manages sensitive, transactional stock and fulfillment flows, while selected concerns have been split into independently persisted services. The most compelling demonstration is how StockPro preserves stock integrity while combining FEFO allocation, locks, reservation expiration, and FIFO waitlist promotion.

### B. Architecture priorities

Give dedicated slides to system/container boundary, core transactional backend, database ownership, identity and scope checks, and asynchronous inventory intake. A focused sequence diagram for reservation/waitlist is more informative than an oversized all-features diagram.

### C. Strong engineering features

- Transactional, all-lines-or-none FEFO reservations and timed release.
- JMS-driven waitlist promotion and inventory intake.
- Scope-aware authorization across client and warehouse relationships.
- Independent schemas and service boundaries for procurement, inventory, billing.
- Versioned anomaly lifecycle with actor/note history.
- Audit interceptor and append-only activity record.
- Customs adapter with simulated SOAP endpoint and failure handling.

### D. Demonstrations

1. Receive/inspect goods and review putaway suggestions.
2. Create order, reserve stock, show FEFO lots and shortage/waitlist promotion.
3. Submit cycle count and inspect asynchronous event/alert or anomaly lifecycle.
4. Submit customs case and show simulated quote plus invoice PDF.

Use a demo environment only; the customs tariff is explicitly simulated.

### E. Suggested slide structure

1. Project and operational problem.
2. User roles and end-to-end warehouse lifecycle.
3. System context and architecture boundary.
4. Runtime containers and service data ownership.
5. Frontend and API communication.
6. Core backend layers and request lifecycle.
7. Core ERD and consistency boundaries.
8. OIDC authentication and authorization scope.
9. Receiving workflow.
10. FEFO reservation/waitlist deep dive.
11. Inventory event processing and anomaly review.
12. Procurement/billing/customs integration.
13. Local infrastructure and deployment evidence.
14. Testing, quality and known coverage gaps.
15. Engineering decisions, trade-offs, open questions.

### F. Visual assets

Potential logos: React, Vite, Java, Jakarta EE, WildFly, Spring Boot, PostgreSQL, Keycloak, Apache Artemis, MongoDB, Docker, Maven, JUnit, Testcontainers, Resilience4j, Apache PDFBox. Use product logos only where visually helpful; avoid implying CI/CD or cloud provider.

### G. Questions a technical jury may ask

- Which component is the system of record for stock, and how is the inventory projection synchronized?
- What is the consistency/recovery behavior if Artemis or an inventory service is unavailable?
- How are concurrent reservations serialized and how are deadlocks/lock contention observed?
- Which authorization checks are enforced at service versus database layers?
- How are the four schema families migrated and rolled back outside the demo environment?
- How are OIDC secrets, TLS, database credentials, and service tokens managed in production?
- What is the production deployment target and how are health, backup, restore, and failover handled?
- What is automated in CI today, and what test coverage is measured?
- How are billing status updates kept current between core and billing?
- What external customs provider will replace the simulated SOAP service?

### H. Critical details not to misrepresent

- The repository does not verify a production cloud host or production topology.
- Compose is local and omits WildFly/core deployment.
- The repository is hybrid, not a fully decomposed microservices system.
- Customs rates are demonstration data and returned as simulated.
- Purchase delivery records do not currently update warehouse stock.
- Payments are recorded references/amounts, with no payment processor.
- Temperature input is manual; physical sensor and push integration are future work per README.
- No checked-in CI/CD workflow or coverage percentage was found.
- Separate DBs mean cross-service joins/foreign keys are not used.

### I. Owner clarification questions

1. What production hosting/runtime topology is intended or currently used?
2. Is there an external CI/CD configuration outside this repository? Which stages and deployment environments?
3. What are the production backup, restore, monitoring, alerting, TLS, secret-management and scaling practices?
4. How is `inventory_history` fed from inventory events in the deployed environment?
5. Are notification service routes actively used by the core, and what delivery channel is planned?
6. What should synchronize procurement receipts to warehouse stock?
7. Which real customs provider/API and payment processor are planned, if any?
8. Are schema upgrades and rollback procedures documented outside this repository?

## 19. Evidence & Verification Index

| Area | Evidence files | What they establish |
|---|---|---|
| Project scope and local setup | `README.md`, `ROADMAP.md` | Intended workflows, local run instructions, explicit pending integrations |
| Build/runtime | `backend/pom.xml`, `frontend/package.json`, `frontend/vite.config.js` | Java target, dependencies, React/Vite build packaging |
| System topology | `docker-compose.yml`, service Dockerfiles | Local containers, versions, ports, volumes, dependencies |
| Core API/security | `StockProApplication.java`, `ApiSecurityFilter.java`, `OidcConfig.java`, `AccessService.java` | API base, request guard, OIDC session and scope access |
| Core domain behavior | `orders/ReservationService.java`, `Waitlist.java`, `ReservationTimer.java`, `receiving/PutawayPlanner.java` | Allocation, locking, timers, planning |
| Service boundaries | `*Resource.java`, Spring controllers, `application.properties` | HTTP routes, JWT/JWK configuration, DB/broker settings |
| Core schema | `backend/src/main/resources/db/migration/V1__...sql` through `V14__...sql` | Core relational entities, constraints, indexes and evolution |
| Service schemas | `billing-service/src/main/resources/schema.sql`, `inventory-svc/.../schema.sql`, `procurement-svc/.../schema.sql` | Service-owned relational data and constraints |
| Frontend behavior | `frontend/src/App.jsx`, feature directories, `catalog/api.js`, `session.js` | UI composition, fetch/session conventions |
| Test evidence | `backend/src/test/java/**`, `procurement-svc/src/test/**`, `infra/keycloak/check-*.py` | Automated unit/integration and demo verification code, not CI execution |
| Identity setup | `infra/keycloak/stockpro-realm.json`, `infra/keycloak/*.py`, `infra/wildfly/*.cli` | Local realm, bootstrap, server integration config |
| Billing/customs | `billing-service/src/main/java/**`, `douane-soap/src/main/java/**` | Billing endpoints and SOAP simulator boundary |

Claims about implemented source behavior should cite these paths in slides. For route details, refer directly to resource/controller method annotations; table in §9 groups route families and is not an OpenAPI specification.

## 20. Missing Information & Clarification Questions

The repository does not establish: production hosting, deployment topology, pipeline/registry, production TLS and ingress, backups/restore, high availability, observability beyond health endpoints, measured performance, coverage percentage, centralized secret management, formal security scanning, service-level objectives, or owner-approved architecture rationale. Notification delivery and inventory projection synchronization need deployment-level confirmation. The owner questions in §18-I should be answered before final slides assert any of those properties.
