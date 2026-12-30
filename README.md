# StockPro

Warehouse management project for a three-person team. This first setup runs the Jakarta EE core on WildFly in IntelliJ. Compose runs PostgreSQL and Keycloak locally.

## Local development

Use JDK 21, Python 3.10+, Node.js 22.12+ with npm, Docker Compose and WildFly 31+ with the full profile.

Run these commands from the project root. On a new checkout the first script creates the ignored `.env` file. It preserves existing passwords and adds missing local secrets.

```sh
infra/keycloak/init-env.sh
infra/keycloak/init-demo.sh
python3 infra/keycloak/init-procurement.py
(cd frontend && npm ci)
(cd backend && ./mvnw clean verify)
```

The second script starts PostgreSQL at 127.0.0.1:5433 and Keycloak at localhost:8180, initializes V1 and V2 if missing, applies the V3 history view through V13 audit log schema, and links seven demo users to their Keycloak subjects. Run it only on the local demonstration database. The local volumes persist after Compose stops. A repeat run keeps existing accounts and assignments. The scripts are for bootstrapping the demo, not general schema upgrades.

Maven runs the React production build and packages the frontend and REST API together in `backend/target/stockpro.war`. The JDBC driver is staged under `backend/target/drivers`. Integration tests start a disposable PostgreSQL 16 container with independent credentials and a random port. Use `./mvnw test` inside backend for unit tests only.

## Suppliers and purchase catalogs (F-15)

Use the demo setup above, including the Keycloak bootstrap. On an existing checkout run `infra/keycloak/init-env.sh` again to add the procurement password, then `docker compose up -d --wait procurement-db keycloak` and `python3 infra/keycloak/init-procurement.py`. The Python script can be repeated on a local demo realm. Windows users can use `python` instead of `python3`.

Start the service in a separate terminal with JDK 21. From PowerShell run `.\procurement-svc\run.ps1`. For a POSIX shell use the following commands from the project root.

```sh
export $(grep -E '^(STOCKPRO_PROCUREMENT_DB_PASSWORD|STOCKPRO_OIDC_ISSUER|STOCKPRO_OIDC_CLIENT_ID)=' .env)
(cd backend && ./mvnw -f ../procurement-svc/pom.xml spring-boot:run)
```

Check `http://127.0.0.1:8092/actuator/health` for status `UP`. Start WildFly as described below. Sign in as `acheteur` (password in `DEMO_ACHETEUR`), open **Suppliers**, add a supplier and choose **Catalog → Add item**. Enter the supplier SKU, description, unit price (MAD, EUR or USD), minimum quantity and lead time in days. Linking an active StockPro article is optional. Use **Edit → Status** to archive or restore records. Archived suppliers keep their catalog in read-only mode.

Open **Purchase orders → New purchase order** to choose one supplier and order one or more active catalog items. Each quantity must meet that offer's minimum and all lines in an order must use the same currency. Expected delivery is calculated from the longest catalog lead time. Open an order and choose **Record delivery** to add a delivery reference and quantities received; partial deliveries are supported. The history shows completion date, actual lead time and days early or late. These records do not post warehouse stock: inventory synchronization is part of the pending inventory service.

For F-17, an administrator sets each article's reorder point in **Articles**. Buyers use **Replenishment** to see shortages and linked active supplier offers. Available stock ignores reservations, expired lots, blocked locations and customs hold. Select an offer to create a purchase order at the shortage quantity or its minimum order quantity, whichever is greater.

Administrators can use **Administration** to provision and disable Keycloak accounts, assign one StockPro role, link CLIENT accounts to a client, and assign warehouse staff to warehouses. New accounts receive a temporary password and must change it at first sign-in. Client and warehouse codes stay fixed after creation; names can be edited. `infra/keycloak/init-procurement.py` grants the server-side core account the Keycloak permissions used by this page. Those credentials stay on the server.

Administrators can search and export activity from **Audit log**. Successful calls to the core business services record the authenticated subject, operation, service/entity, entity ID when available, timestamp and remote IP. The database rejects updates and deletes to the audit table.

Warehouse managers can open **Delegations** to grant another warehouse manager access to a directly assigned warehouse for 1–30 days. They can revoke an active delegation early. Expired and revoked grants stop contributing to warehouse access immediately; the history remains available.

WildFly enforces the linked `ACHETEUR` identity on `/api/v1/procurement` and obtains a Keycloak client credentials token server-side. The Spring service validates the issuer, signature, token lifetime, audience `procurement-svc`, authorized client and client role `catalog.manage`. Only the core service account receives this role. No technical token is sent to the browser. WildFly uses `STOCKPRO_PROCUREMENT_URL` (default `http://127.0.0.1:8092`). The service uses `STOCKPRO_PROCUREMENT_DB_URL` (default `jdbc:postgresql://127.0.0.1:5434/stockpro_procurement`) and initializes its own schema on startup.

Run `(cd backend && ./mvnw -f ../procurement-svc/pom.xml verify)` for service tests. On a **disposable** deployment with both databases, demo users and both applications, run `python3 infra/keycloak/check-procurement.py --disposable-env /path/to/test.env`. The integration check creates suppliers, prices and an article. The test configuration uses the same keys as the login checks.

## Inventory intake (F-19)

Run `infra/keycloak/init-env.sh`, then `python3 infra/keycloak/init-procurement.py` to configure the core service role for the inventory API. Start the independent inventory database and durable Artemis broker with `docker compose up -d --wait inventory-db artemis`. Start the Spring Boot service from the repository root:

```sh
set -a
. ./.env
set +a
(cd backend && ./mvnw -f ../inventory-svc/pom.xml spring-boot:run)
```

WildFly validates the signed-in warehouse role and scope, derives the expected stock quantity, and forwards cycle counts and anomalies using its server-side service token. The inventory API acknowledges after queuing each event; an Artemis listener stores it idempotently in the inventory database. Use **Inventory** as ADMIN, CHEF_ENTREPOT or PREPARATEUR. Count and anomaly queue processing is separate from the F-20 anomaly review lifecycle.

## Anomaly review (F-20)

ADMIN and CHEF_ENTREPOT users can open **Anomaly review** to filter and review reported issues in their authorized warehouse scope. The workflow permits `DECLAREE → EN_VERIFICATION → CORRIGEE/REJETEE → CLOTUREE`; every transition requires a note and records its actor and timestamp. Version checks reject stale updates, and the history remains available after closure.

## Warehouse reports (F-30–F-32)

Open **Warehouse reports** as an administrator or warehouse manager. Filter by warehouse, client, article family, and inclusive Casablanca dates. The daily activity chart, PDF and Excel use the applied filters. Current occupancy uses the live stock snapshot. The period KPIs include picking throughput from closed waves, parcel weight discrepancies, time from scheduled dock start to putaway, and stock turnover reconstructed from confirmed movements. The revenue card shows invoices less credit notes issued in the selected period. It is available to administrators across all warehouses and families because billing records amounts by client.

With the local demo stack running and demo receipts, shipments and invoices in the default 30-day period, run `python3 infra/keycloak/check-reports.py`. It checks filters, warehouse scope and both downloads. Add `--output-dir /path/to/local/folder` to retain the exports for inspection.

## Inventory alerts (F-21)

Open **Inventory alerts** as ADMIN, CHEF_ENTREPOT or PREPARATEUR. Managers set minimum and maximum Celsius limits for each zone that contains `FROID` locations. Temperature readings posted through the authenticated inventory API are checked and any out-of-range reading is stored as an alert immediately. Cycle counts generate an alert when the absolute variance is greater than 2% of expected quantity; a non-zero count against an expected zero is treated as critical. Alert history is filtered to the caller’s warehouse assignments. The current screen supports authenticated reading entry; physical sensor connectivity and push delivery through `notification-svc` remain future integrations.

## Billing and customs (F-22–F-24)

Run `infra/keycloak/init-env.sh` and `python3 infra/keycloak/init-procurement.py` to add the billing database password and the core-to-billing service role. Start the isolated database, customs SOAP simulator and billing service with:

```sh
docker compose up -d --build --wait billing-db douane-soap billing-service
```

The customs WSDL is served at `http://127.0.0.1:8085/services/customs?wsdl`; the quote operation accepts a 6–10 digit tariff code, ISO alpha-2 origin and declared value in MAD. The duty schedule is demonstration data, clearly returned with `simulated=true`, and must not be used for actual customs declarations.

COMPTABLE users add or pause approved recurring monthly charges per client and can generate a period’s invoices. WildFly sends warehouse usage to billing at 00:10 UTC on the first day of each month for the previous month. Manual and scheduled generation both create at most one invoice per client and month. The demo rates in MAD are configurable through Compose: STOCKPRO_STORAGE_RATE (2.00 per occupied location per UTC day), STOCKPRO_PICKING_RATE (5.00 per distinct order line picked during the month), and STOCKPRO_SHIPPING_RATE (30.00 per departure). Storage uses the movement ledger, including balances carried into the month. A location occupied for any part of a day counts once per client. Generate completed months only, since issued invoices are preserved. CLIENT users see their own invoices, payment records and downloadable PDFs. Payments store an amount and reference; no external payment processor is connected. TRANSITAIRE users can submit customs cases. If SOAP is unavailable, the case remains `EN_ATTENTE_DOUANE` and retries through a Resilience4j circuit breaker. Successful customs quotes are included in the client’s invoice for that month. The core refreshes unpaid invoice counts from billing before an outbound order is prepared or submitted.

## WildFly in IntelliJ

1. Import `backend/pom.xml` as Maven with JDK 21. Create a local WildFly run configuration using `standalone-full.xml`. Prefer a dedicated server configuration for this project.
2. Set the server environment variables from the root `.env` file in the run configuration. Compose reads that file automatically. WildFly needs `STOCKPRO_DB_URL`, `STOCKPRO_DB_USER`, `STOCKPRO_DB_PASSWORD`, `STOCKPRO_APP_URL`, `STOCKPRO_OIDC_ISSUER`, `STOCKPRO_OIDC_CLIENT_ID` and `STOCKPRO_OIDC_SECRET`. Keep the admin and demo passwords out of the server configuration.
3. Start the server without the WAR for the first run. Set `WILDFLY_HOME` to your WildFly installation directory in the terminal. Run the following once from the repository root against the default management port (9990).

```sh
"$WILDFLY_HOME/bin/jboss-cli.sh" --connect --file=infra/wildfly/postgres.cli
"$WILDFLY_HOME/bin/jboss-cli.sh" --connect --file=infra/wildfly/security.cli
```

The security script creates a StockPro-specific WildFly domain to propagate Jakarta Security identities to EJBs. The database script deploys the JDBC driver and registers `java:jboss/datasources/StockProDS` in the running server configuration. It skips existing resources and tests the pool. Expect a true result. The server resolves credentials from environment variables.

4. Add `backend/target/stockpro.war` to IntelliJ's Deployment tab with context root `/stockpro`. Use port 8080 and the hostname `localhost` to match the registered OIDC callback. Keep Keycloak running before deployment.

## Authentication configuration

The local defaults are in `.env.example`. Run `infra/keycloak/init-env.sh` after pulling configuration changes. It adds missing settings to the ignored `.env`. Use base URLs without a trailing slash.

- `STOCKPRO_APP_URL` includes the deployed context path. WildFly and the realm import append `/Callback` to this value.
- `STOCKPRO_OIDC_ISSUER` is the full realm URL. For local Docker use the port published through `STOCKPRO_KEYCLOAK_PORT`. WildFly reads the logout endpoint from the provider metadata.
- `STOCKPRO_OIDC_CLIENT_ID` identifies the confidential client. For an existing realm, synchronize any client ID or callback changes in the Keycloak console before redeploying. The initial import skips an existing realm.

## Local sign-in

Open [StockPro](http://localhost:8080/stockpro/), select **Sign in with Keycloak** and use a username below with the matching password from the root `.env`. After sign-in, React opens the dashboard selected by the server. **My access** shows your linked account and roles. Use **Sign out** and confirm in Keycloak before switching roles. See the [frontend guide](frontend/README.md) for the development proxy and the data available to each role.

| Username | Password variable | Demo assignment |
|---|---|---|
| admin | DEMO_ADMIN | StockPro administrator |
| chef_entrepot | DEMO_CHEF_ENTREPOT | Warehouse DEMO-A |
| preparateur | DEMO_PREPARATEUR | Warehouse DEMO-A |
| acheteur | DEMO_ACHETEUR | Purchasing |
| transitaire | DEMO_TRANSITAIRE | Customs |
| comptable | DEMO_COMPTABLE | Billing |
| client | DEMO_CLIENT | Client DEMO-A |

The separate [Keycloak console](http://localhost:8180/admin/) uses `localadmin` and `KC_ADMIN_PASSWORD`. The development realm requires 12 characters and temporarily locks accounts after five failed attempts. Realm import runs on first creation. Editing the JSON or local passwords does not update an existing realm. Keep the generated `.env` with its corresponding local volumes.

### Articles and locations

The sidebar contains **Overview** and **My access** for every role. Use **Menu** on small screens.

| Role | Articles | Locations |
|---|---|---|
| ADMIN | Manage client-owned articles, lots, history and files | Create warehouses and manage their layout |
| CHEF_ENTREPOT | Search assigned stock and view scoped history | Manage zones, aisles and storage locations in assigned warehouses |
| CLIENT | Search own articles and view own history and files | No layout access |

Sign in as admin, choose **Locations**, then add a zone, an aisle and a location. Choose **Articles → New article** to register a client’s first lot. New lots have zero stock until a receipt is posted. Search returns one row per lot and storage location with exact quantity and expiry filters. Article ownership stays fixed after creation. An article with stock cannot be archived. An occupied location can only increase capacity.

Uploads use a generated storage key under `~/.stockpro/documents` on WildFly unless `STOCKPRO_DOCUMENT_DIR` specifies a persistent directory outside the web root. PDF, JPEG and PNG files must match the supplied content type and extension, pass parsing and fit within 10 MiB. Images are limited to 20 megapixels. Files download as attachments.

Article timelines include movements and any inventory events present in the V3 read model. The inventory microservice is still pending. The API uses session authentication and requires `X-StockPro-Request: 1` for mutations. Keep cross-origin access disabled.

For a **disposable** WildFly setup with a fresh demo database only, run `python3 infra/keycloak/check-catalog.py --disposable-env PATH_TO_TEST_ENV`. This writes records and files. Use the regular login check for read-only authorization testing.

### Receptions (F-06)

The local demo grants receiving duties to the preparateur at Depot A and gives each demo client a provisional limit of 100 occupied locations if no contract exists. To add an optional example lot and reserve location after demo initialization, run this from the project root.

```sh
docker compose exec -T postgres sh -c 'psql -X -v ON_ERROR_STOP=1 -1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -' < infra/keycloak/receiving-example.sql
```

1. As ADMIN, open **Receptions → + Arrival notice**. Choose Depot A, client Alpha, the operator and a due date. Add 10 units of DEMO-IN / DEMO-LOT with RESERVE storage.
2. As the assigned PREPARATEUR or the warehouse's CHEF_ENTREPOT, choose **Inspect delivery**. Enter 10 received and 2 rejected with a reason.
3. Choose **Review putaway**. Check the locations and choose **Confirm receipt**. The article gains 8 units. Review the completed receipt and article history. If capacity changed, review a new proposal.

The write test `python3 infra/keycloak/check-receptions.py --disposable-env "$DEMO_TEST_ENV"` requires a fresh isolated deployment with demo accounts and empty locations, before loading the optional example. It posts real receipts in that deployment.

### Outbound orders (F-07)

Sign in as `client` and select **Outbound orders → + New order**. Confirm your organization, choose a fulfillment warehouse, select active articles and enter quantities. Enter the delivery address and carrier name, then check the summary before submitting. For the optional example above, use Depot A and DEMO-IN.

Only CLIENT accounts can use `/api/v1/orders`. The server derives ownership from the signed-in profile. A session-scoped stateful EJB holds one draft per session. Reviewing a new selection invalidates older review tokens. Cancel discards the draft. Submitted orders appear in the client's history and dashboard count. Status starts at **Awaiting reservation**. Use **Reserve stock** to request a hold.

RM-06 blocks orders when more than two invoices are unpaid. The local `solde_client` table must be populated for each client. Demo accounts start with zero unpaid invoices. Billing synchronization is pending.

Run `python3 infra/keycloak/check-orders.py --disposable-env "$DEMO_TEST_ENV"` against an isolated deployment initialized with both demo clients. It creates articles and an order and tests role access, mixed ownership, session isolation, cancellation and duplicate submission.

### FEFO reservations (F-08)

1. Confirm a receipt (F-06) so the client has available stock at the fulfillment warehouse.
2. As `client`, open **Outbound orders** and choose **Reserve stock** on a submitted order. The server selects the lots. It either holds every line or returns a shortage with no change to balances.
3. Review the lot quantities and deadline. **Validate order** retains stock for picking. **Cancel order** releases the hold. Unvalidated orders expire after 24 hours. A scheduled EJB checks overdue holds every minute.
4. Check **Articles** for on-hand, reserved and available quantities. Reservation does not reduce physical stock.

Only the owning CLIENT may POST to `/api/v1/orders/{id}/reserve`, `/validate` or `/cancel`. Actions use the existing session and mutation header. Stale actions and shortages return HTTP 409. A shortage returns the code `WAITLIST_AVAILABLE`.

### Waiting list (F-09)

On an existing database apply `V7__waitlist.sql` before deploying the new WAR. WildFly needs the full profile with messaging enabled.

In **Outbound orders**, choose **Reserve stock**. If stock is short, choose **Join waiting list** (`POST /api/v1/orders/{id}/waitlist`). No partial quantities are held. You can cancel a waiting order to leave the queue.

After a receipt, cancellation or expiry, a JMS consumer offers eligible stock to waiting orders in queue order for each client, warehouse and article. Refresh **Outbound orders** to see the assigned FEFO lots and deadline. Validate within **4 hours** or the timer cancels the order and passes the stock to the next eligible order. Direct reservations still last 24 hours.

For a fresh isolated test deployment, load `infra/keycloak/fefo-test.sql` after demo initialization, then run `python3 infra/keycloak/check-reservations.py --disposable-env "$DEMO_TEST_ENV"`. This writes test stock and orders. It covers role restrictions, concurrent reservations, expiry ordering, customs and blocked locations, remote stock, shortages and cancellation.

### Dock schedule and carrier reminders (F-10)

Apply `backend/src/main/resources/db/migration/V8__dock_schedule.sql` to an existing database before deploying. Start the local SMTP capture service with `docker compose up -d mailhog`. New demo setups include both steps.

In **Receptions → Expected**, select **Book dock** on an open arrival notice. Enter a dock code, date, start and end times (Africa/Casablanca), carrier and email. Booking a different date updates the expected date. Open **Dock schedule** to view the selected day in chronological order. Edit or remove a booking before inspection. Removing a booking keeps the arrival notice and its last expected date.

Admins can schedule any warehouse. Warehouse managers can edit assigned warehouses. Operators see their assigned receipts without carrier email. Concurrent bookings on the same dock cannot overlap. Back-to-back appointments are allowed.

The timer runs every minute. It sends a reminder during the hour before arrival and retries failed SMTP submissions until the appointment starts. Changed bookings reset the reminder. Completed and unscheduled arrivals are skipped. For a local test, choose a start 5–10 minutes from now and check [MailHog](http://localhost:8025). MailHog captures the email locally. It does not deliver to external addresses. WildFly defaults to `STOCKPRO_SMTP_HOST=127.0.0.1` and `STOCKPRO_SMTP_PORT=1025`.

Run `python3 infra/keycloak/check-docks.py --disposable-env "$DEMO_TEST_ENV"` against a disposable demo deployment to test access, conflicts, scheduling and cancellation.

### Picking waves (F-11)

Apply `V9__picking.sql` before deployment. Set `affectation_entrepot.preparation` for each authorized picker and warehouse. The demo setup grants this to the PREPARATEUR at Depot A. Keycloak roles still control access.

1. As CLIENT, reserve and validate one or more outbound orders.
2. As CHEF_ENTREPOT, open **Picking waves → New wave**. Choose one managed warehouse, an available picker and up to 50 validated orders. A picker can have at most two active waves across all warehouses.
3. As PREPARATEUR, open **Picking waves**. Follow the list by zone, aisle and bin. Check the order, lot and quantity before confirming each pick. Each confirmation removes the allocated units from physical and reserved balances and records a stock movement. An order becomes picked after its last allocation. The wave closes when all its orders are picked.
4. Use **Completed** for the picking history. Refresh to view work recorded in other sessions.

Run `python3 infra/keycloak/check-picking.py --disposable-env "$DEMO_TEST_ENV"` on a fresh isolated demo deployment after loading `infra/keycloak/fefo-test.sql`. The test consumes stock. Use a separate fresh deployment for the F-08/F-09 checks.

### Packing checks (F-12)

Apply [V10](backend/src/main/resources/db/migration/V10__packing.sql) before deploying to an existing database. Configure the instructor’s compatibility table as described in [database.md](docs/database.md#packing-f-12). No official compatibility data is included.

1. As the assigned PREPARATEUR, open **Packing → Ready to pack** after picking a complete order. Choose **Pack order**. The first parcel contains the picked quantities by default. Reduce a quantity and select **Add parcel** to move the remainder to another parcel.
2. Enter each measured weight in whole grams. **Check and save** rejects incorrect totals. A deviation greater than 5% or an incompatible or unverified mix of different danger classes blocks the affected parcel. The expected weight is the sum of the catalog item weights without packaging tare.
3. As the CHEF_ENTREPOT for that site, review **Packing → Blocked**. Each release requires a justification. The order becomes packed only when all parcels have passed or been released.
4. As CLIENT, refresh **Outbound orders** to see the release alerts. Internal justifications are not shared.

To test, start with an isolated demo database. Load `infra/keycloak/fefo-test.sql` followed by `infra/keycloak/packing-test.sql`. Use `python3 infra/keycloak/check-packing.py --disposable-env "$DEMO_TEST_ENV"` on this deployment only. The fixture uses fictional classes and the test consumes stock.

### Shipment departure and tracking (F-13)

Apply [V11](backend/src/main/resources/db/migration/V11__shipments.sql) before deploying to an existing database. New demo setups include the migration.

1. As CHEF_ENTREPOT, open **Shipments → Ready to ship**. Confirm the recipient, destination and parcel list. **Record departure** opens a form with the requested carrier already filled in.
2. Enter the actual carrier and tracking number. Select **Confirm departure** once all parcels have left the warehouse. This records a single departure for the entire order. The original carrier request stays on the order.
3. As CLIENT, open **Shipments** or refresh **Outbound orders**. The actual carrier, tracking number and departure time are visible. Use **Copy** to copy the tracking number. Search **Shipments** by carrier or tracking number. The manager can search assigned warehouses under **Departures**.

Tracking shows the confirmed warehouse departure. It does not poll an external carrier for delivery events. All timestamps are displayed in the browser’s local time.

Run `python3 infra/keycloak/check-shipping.py --disposable-env "$DEMO_TEST_ENV"` against an isolated demo deployment with `infra/keycloak/fefo-test.sql` loaded. The test creates and picks orders, checks packing holds, races two departures and verifies tracking visibility and stock balances.

### Delivery notes and parcel labels (F-14)

In **Shipments → Ready to ship**, the warehouse manager can download the delivery note and labels once every parcel has passed packing checks or been released. Before dispatch, the PDFs show the requested carrier and mark the departure as pending. Reprint from **Departures** for the actual carrier and tracking number. The delivery note also shows the confirmed departure in Casablanca time.

- **Delivery note (PDF)** prints on A4 with the destination, order lines, unit totals and signature area. After departure the owning client can download it from **Shipments** or **Outbound orders**.
- **Parcel labels (PDF)** contains one 100 × 150 mm page per parcel. Print at actual size. Each QR code contains `SP-<orderId>-<parcelId>`. It encodes no address or external link. Only managers of the relevant warehouse can download labels.

The REST paths are `GET /api/v1/shipments/{order}/delivery-note.pdf` and `GET /api/v1/shipments/{order}/labels.pdf`. PDFBox and ZXing are packaged in the WAR. No new migration or storage directory is required. The server uses its installed fonts for scripts outside the embedded font’s coverage.

The F-13 integration script above also exercises PDF permissions and response headers. Maven tests render sample documents under `backend/target/pdf-preview` and decode the QR codes at 203 dpi.

### Verify authorization

Use Python 3.10 or newer. Run `python3 -m unittest discover -s infra/keycloak` for offline checks. Run `python3 infra/keycloak/check-login.py` with WildFly deployed. The script reads the generated root `.env` or an alternate `--env-file` with simple KEY=value entries. Process environment variables take precedence. It exercises the browser authorization code flow for every role, checks role and ownership decisions, and confirms logout. No password grant is enabled.

| GET under `/stockpro/api/v1` | Expected response |
|---|---|
| `/me` | 200 for a linked user, 401 without a session |
| `/me/dashboard` | 200 with role-specific counts and assignments, 401 without a session |
| `/me/admin` | 204 for ADMIN |
| `/me/clients/{id}` | 204 for CLIENT with that client ID |
| `/me/warehouses/{id}` | 204 for CHEF_ENTREPOT assigned to that warehouse |

The permission probes return 403 and log denied access for authenticated users without permission. Use the EJB guards in future business services. Temporary delegations, role-specific business DTOs, and Gateway bearer tokens are separate work. This local HTTP profile uses Keycloak development mode. Production requires HTTPS, secure cookies, production identity storage and a separate realm configuration without demo users.

## Hosting and grading

Keep the local Docker database for the offline grading setup. For optional hosted deployment, supply these variables to a separate WildFly environment through the host's secret settings. Keep the local Compose file and local credentials independent.

- `STOCKPRO_DB_URL=jdbc:postgresql://<neon-host>:5432/<database>?sslmode=verify-full`
- `STOCKPRO_DB_USER` and `STOCKPRO_DB_PASSWORD` from the hosted database role

Use a trusted CA certificate for the JDBC connection. Keep credentials out of the URL. Each environment has independent data. Automatic JPA schema creation is disabled. See the [database design and migration setup](docs/database.md) for entity relationships, assumptions and migration instructions.

## Internal warehouse portal

Open `/stockpro/internal/receiving` or use **Warehouse portal** in the dashboard
sidebar. Managers can inspect receipts in their warehouse scope. Preparers can
inspect receipts assigned to them. Administrators can view the receipt lists.
The French and English JSP screens let staff enter counts, review the putaway
plan, and confirm accepted units into stock.

## API gateway and service discovery

Start the gateway and its four registered services from the project root:

```sh
docker compose up -d --build --wait api-gateway procurement-svc inventory-svc billing-service notification-svc
```

The gateway listens on localhost:8090. Eureka's registry is at localhost:8761.
If inventory or procurement are already running as local Java processes, stop
them before Compose starts their containers on the same ports. WildFly still
serves the browser dashboard and its session API on port 8080.

Use a Keycloak Bearer token and the service's existing permissions for these routes:

| Service | Example URL path |
| --- | --- |
| Procurement | `/services/procurement-svc/api/v1/suppliers` |
| Inventory | `/services/inventory-svc/api/v1/inventory/alerts` |
| Billing | `/services/billing-service/api/v1/billing/invoices` |
| Notifications | `/services/notification-svc/api/v1/notifications` |

The gateway resolves each route through Eureka, forwards the token, and adds an
`X-Correlation-Id` header. It blocks the internal outbox endpoints. The local
gateway allows 100 requests per authenticated subject per fixed UTC minute.
The counter lives in the gateway instance. Use a shared counter before running
multiple gateway replicas.

Standalone service builds can opt into discovery with
`STOCKPRO_DISCOVERY_ENABLED=true`, `STOCKPRO_DISCOVERY_URL`, and
`STOCKPRO_DISCOVERY_HOST`. The advertised hostname must be reachable from the
gateway.

## Local monitoring

Start the application stack first, then run:

```sh
docker compose up -d prometheus grafana stockpro-metrics
```

Open the [StockPro service overview](http://localhost:3000/d/stockpro-overview)
and [Prometheus targets](http://localhost:9090/targets). Grafana is a read-only
local viewer and both published monitoring ports are bound to loopback.

Prometheus scrapes the six Spring services, WildFly and Keycloak. It also reads
Artemis queue counts and checks the customs WSDL through the dependency exporter.
Only the inventory, notification, refresh and dead-letter queues are exported.
The dashboard shows Spring HTTP traffic and p95 latency from Actuator histograms.
Send a few app requests and allow two scrape intervals for the rate charts.

WildFly must be running with metrics enabled on port 9990, as in the local
standalone configuration. The scrape uses Docker Desktop's
`host.docker.internal`. On Linux, configure that hostname or change the target
to an address reachable from Prometheus.
