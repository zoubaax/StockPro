# StockPro — Project Roadmap & Implementation Phases

> **Stack:** WildFly 31+ (Jakarta EE 10, Java 21) · Spring Boot 3 (Microservices & Spring Cloud Gateway) · React + Vite (`frontend/`) · Keycloak 24+ · PostgreSQL 16 (Docker locally and for grading / Testcontainers for integration / optional Neon hosting) · MongoDB 7 · Redis · ActiveMQ Artemis · JAX-WS (Douane SOAP) · Prometheus + Grafana · Docker Compose

---

## Scope for three students

Section 10 excludes supervision and warehouse chat (F-28 and F-29). Real-time notifications, inventory alerts, reporting and observability remain in scope. Start with the core while one contributor is active. See [local setup](README.md).

## Target Monorepo Structure

```text
StockPro/
├── backend/                  # Cœur Jakarta EE 10 (WildFly 31+) + Portail interne (JSP/JSTL)
├── frontend/                 # Espace client (React + Vite + Tailwind)
├── api-gateway/              # Spring Cloud Gateway (JWT, rate limiting, correlation ID)
├── discovery-server/         # Eureka (service discovery for Gateway + microservices)
├── procurement-svc/          # Spring Boot 3 (achats, fournisseurs, RM-04)
├── inventory-svc/            # Spring Boot 3 (comptages, écarts, RM-05)
├── billing-service/          # Spring Boot 3 (factures, PDF, client SOAP Douane, RM-03)
├── notification-svc/         # Spring Boot 3 (MongoDB, MailHog email, SMS, WebSocket)
├── douane-soap/              # JAX-WS SOAP simulator (separate container)
├── infra/                    # Keycloak realm export, Prometheus/Grafana configs, init SQL
├── .env.example              # Environment template (no secrets committed)
└── docker-compose.yml        # Full stack orchestration
```

---

## Phase 1 — Foundation, Environment & Shared Infrastructure

**Goal:** Get the monorepo, build tooling, and shared Docker infrastructure running cleanly.

- [x] Upgrade `backend/pom.xml` to **Java 21** and **Jakarta EE 10** (`10.0.0`) + PostgreSQL JDBC driver staged for WildFly deployment.
- [x] Configure `backend/src/main/resources/META-INF/persistence.xml` for **JPA 3.1 / Hibernate** (JTA datasource via environment variables).
- [ ] Create `.env.example` (DB URLs/credentials, Keycloak realm/client secrets, mail, ports).
- [ ] Create `docker-compose.yml` with separate networks (`frontend`, `backend`, `data`), healthchecks, and named volumes for shared infrastructure:
  - **PostgreSQL 16** (1 database per service: `stockpro_core`, `stockpro_procurement`, `stockpro_inventory`, `stockpro_billing`)
  - **MongoDB 7** (`stockpro_notifications`)
  - **Redis** (Gateway rate limiting & sessions)
  - **ActiveMQ Artemis** (1 queue for counts/anomalies, 1 topic for business events, DLQ)
  - **Keycloak 24+** (`stockpro` realm with 7 roles: `ADMIN`, `CHEF_ENTREPOT`, `PREPARATEUR`, `ACHETEUR`, `TRANSITAIRE`, `COMPTABLE`, `CLIENT`; password policy + lockout)
  - **MailHog** (SMTP test server)
  - **Prometheus + Grafana** (metrics & dashboards)

---

## Phase 2 — Cœur Jakarta EE (`backend/` on WildFly 31+)

**Goal:** Build the core warehouse domain, business rules, internal JSP/JSTL portal, REST APIs, and JMS/WebSocket integration.

### 2.1 Domain & Persistence (JPA / Hibernate)
- [x] **16 JPA entities** covering `1-1`, `1-N`, `N-N` relationships, `@Embeddable`, `@Version` (optimistic locking), `@PrePersist`, and `@Inheritance` (e.g., `Mouvement` → `Entree`, `Sortie`, `Transfert`).
- [x] Named queries for client article lookup and movement history.
- [x] **Criteria API** for paginated multi-criteria search (`F-05`).
- [x] **Bean Validation** (standard + custom validators for `RM-02`).
- [ ] Seed dataset loader (`D-11`: 2 warehouses, 2,000 locations, 500 items, 10 clients, 20 suppliers, 1 account per role).

### 2.2 Business Logic (EJB & Business Rules)
- [x] `@Stateless` services for Articles/Locations (`F-01`–`F-05`), role-scoped REST endpoints and React sidebar.
- [ ] Feed inventory counts and anomalies into the F-03 read model from inventory-service.
- [x] Receiving notices, inspection, putaway and transactional stock updates with role-scoped REST and React screens (`F-06`).
- [x] FEFO allocation, concurrent order protection, validation, cancellation and 24-hour expiry with client dashboard (`F-08`).
- [x] Waiting list with FIFO priority per article, JMS reassignment after receiving or release, and 4-hour offers (`F-09`).
- [x] Dock appointments, conflict checks, daily schedule and carrier reminders (`F-10`).
- [x] Picking waves for validated orders, aisle-grouped routes, two active waves per picker and concurrent pick protection (`F-11`).
- [x] Parcel checks, manager release with justification and JMS client alerts (`F-12`, `RM-02`).
- [ ] Import the instructor-provided hazard compatibility data when available. Unlisted mixed classes require review.
- [x] Shipment departure, carrier and tracking number, warehouse history and client tracking (`F-13`).
- [x] A4 delivery notes and 100 × 150 mm parcel labels in PDF, including per-parcel QR codes (`F-14`).
- [x] Admin user, role, client and warehouse management (`F-33`).
- [x] Temporary warehouse delegation between warehouse managers (`F-35`), with 1–30 day expiry, early revocation and access checks.
- [x] `@Stateful` EJB for multi-step outbound orders, CLIENT-scoped REST and React wizard (`F-07`).
- [ ] `@Singleton @Startup` for reference caches & dashboard aggregation.
- [x] `@Schedule` Timer EJB for `RM-01` (24h reservation expiry and 4h waiting-list offer expiry).
- [x] Carrier reminders via EJB timer and Jakarta Mail with MailHog (`F-10`).
- [ ] `@Asynchronous` methods + explicit JTA transactions (`REQUIRED`, `REQUIRES_NEW`).
- [x] `@AroundInvoke` audit interceptor for `RM-08` (append-only audit log: user, action, entity, timestamp, IP), with admin search and CSV export.
- [ ] Enforce `RM-06` (capacity, client contract & unpaid invoices).
- [x] `RM-07` concurrent picking and reservation locking.

### 2.3 Security, Web Layer (Portail Interne), REST & Real-Time
- [x] **Jakarta Security** with Keycloak OIDC, seven local accounts, EJB roles and current client / warehouse permission checks.
- [ ] Apply guards across business endpoints, add temporary delegations and field filtering (`S-06`–`S-08`).
- [ ] **Servlets + 3 Filters + 1 Listener:** security headers (`CSP`, `X-Content-Type-Options`, `X-Frame-Options`, `HSTS`), request logging, UTF-8 encoding, multipart file upload (`F-04`, MIME/size validation, outside web root).
- [ ] **JSP / JSTL (Portail Interne):** zero scriptlets, `c:` & `fmt:` i18n (FR/EN), at least 1 custom `.tag`, shared layout, CSRF tokens (`S-09`), XSS escaping (`S-10`).
- [ ] **JAX-RS (`/api/v1`):** OpenAPI/Swagger docs, DTOs only (no exposed JPA entities), `ExceptionMapper`.
- [ ] **WebSocket:** authenticated notifications and alerts (F-26, RM-05).
- [ ] **JMS (MDB + Producers):** publish domain events to topic, consume counts/anomalies from queue, configure DLQ.
- [x] **Reporting & Exports (`F-30`–`F-32`):** Warehouse KPIs, scoped filters, daily activity chart, PDF reports and Excel exports.

---

## Phase 3 — SOAP Simulator & Microservices

**Goal:** Build the external Douane SOAP service and the 4 Spring Boot 3 microservices with isolated databases.

- [x] **`douane-soap`:** Standalone JAX-WS SOAP service container returning demonstration customs duties/taxes by nomenclature & origin, with a generated WSDL.
- [ ] **`notification-svc`:** Consumes JMS/RabbitMQ events (`F-25`), persists notification history in **MongoDB** (`F-27`), sends emails via **MailHog** (`F-26`), simulates SMS, and pushes real-time notifications.
- [x] **`procurement-svc` (`F-15`):** Suppliers and purchase catalogs.
- [x] **`procurement-svc`:** Purchase orders and supplier delivery tracking (`F-16`), plus purchase history and actual supplier lead times (`F-18`).
- [x] **`procurement-svc`:** Replenishment alerts and proposals (`F-17`, `RM-04`): article reorder points, valid available-stock calculation, linked active supplier offers and one-click purchase orders. Expired, blocked and customs-hold stock is excluded from availability.
- [x] **`inventory-svc`:** Async cycle count & anomaly intake (`F-19`) through persistent JMS with an isolated PostgreSQL database and core-role-protected submission paths.
- [x] **`inventory-svc`:** Anomaly lifecycle `DECLAREE → EN_VERIFICATION → CORRIGEE/REJETEE → CLOTUREE` (`F-20`) with versioned transitions, warehouse-scoped review, required notes, and append-only transition history.
- [x] **`inventory-svc`:** Critical cycle-count variance detection above 2%, per-cold-zone temperature limits, immediate out-of-range reading alerts and a warehouse-scoped alert history (`F-21`, `RM-05`).
- [x] **`billing-service`:** Monthly automated invoices from accountant-managed recurring charges, client invoice PDFs and recorded payments (`F-22`, `F-24`); JAX-WS customs client, Resilience4j circuit breaker and retryable `EN_ATTENTE_DOUANE` cases (`F-23`).
- [ ] **Billing integration:** Connect customs cases to actual goods/stock holds and import outcomes. Rates in `douane-soap` are demonstration values; confirm the official fee schedule before operational use.

---

## Phase 4 — API Gateway & Espace Client (`frontend/`)

**Goal:** Unify routing, security, and the client-facing React application.

- [ ] **`discovery-server`:** Eureka service registry + centralized configuration.
- [ ] **`api-gateway` (Spring Cloud Gateway):**
  - Routes `/api/**` to WildFly and microservices.
  - OAuth2 Resource Server JWT validation (signature, expiration, audience).
  - Redis-backed rate limiting (`100 req/min/user`, `S-14`).
  - Correlation ID propagation (`D-14`).
- [ ] **`frontend/` (React + Vite + Tailwind — Espace Client):**
  - [x] Keycloak OIDC through the WildFly session and role-based React dashboard for all seven roles.
  - [x] Client shipment history and tracking on outbound orders (`F-13`).
  - Views: Client Stock (`F-05`), Multi-step Outbound Orders (`F-07`, `RM-01`), Invoices & Payments (`F-24`), Real-time Notifications (`F-26`, `F-27`).

---

## Phase 5 — Testing, Observability, Containerization & CI/CD

**Goal:** Meet all quality gates, security checks, and one-command deployment (`docker compose up -d`).

- [ ] **Automated Tests:** JUnit 5 + Mockito + Testcontainers (`RM01Test` through `RM08Test`), minimum **60% JaCoCo** coverage on core business logic.
- [ ] **Observability (`D-12`–`D-14`):** Health/metrics endpoints (MicroProfile Health/Metrics on WildFly, Spring Actuator on microservices), JSON structured logs with correlation ID, Grafana dashboard (RPS, latency, errors, JMS queue depth).
- [ ] **Dockerfiles & Compose (`D-08`–`D-10`):** Multi-stage Maven builds with non-root runtime user for every service; `docker-compose.yml` (local build) & `docker-compose.prod.yml` (GHCR images).
- [ ] **GitHub Actions (`D-01`–`D-07`):**
  - `ci.yml`: Maven build → unit/integration tests → JaCoCo ≥ 60% → SonarCloud → OWASP Dependency-Check & Trivy scan.
  - `release.yml`: On tag `v*`, build & push Docker images to GHCR (`v0.1.0`, `v0.2.0`, `v1.0.0`).
- [ ] **Deliverables:** `README.md` (architecture, URLs, test accounts, CI badges), OpenAPI/Swagger + WSDL + Postman collection, Technical Report (15–25 pages PDF), 5-min demo video.
