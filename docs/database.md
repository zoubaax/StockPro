# StockPro database design

The first migration covers the warehouse foundation of F-01 through F-05. V2 adds the user and permanent warehouse assignments. [V3](../backend/src/main/resources/db/migration/V3__article_history.sql) combines movement history with a local projection of inventory counts and anomalies. The inventory service will populate the projection by event ID. Waiting lists, temporary delegations and audit events remain planned. Section 10 excludes F-28 and F-29 for this three-person project.

## Warehouse and ownership · V1

Read each line from left to right. A pair of bars means exactly one, a circle means optional, and a fork means many.

```mermaid
erDiagram
    CLIENT ||--o| CONTRAT_CLIENT : "has current terms"
    CLIENT ||--o{ ARTICLE : owns
    FAMILLE_ARTICLE o|--o{ ARTICLE : groups
    ARTICLE ||--o{ DOCUMENT_ARTICLE : describes
    ARTICLE ||--o{ LOT : identifies
    ENTREPOT ||--o{ ZONE : contains
    ZONE ||--o{ ALLEE : contains
    ALLEE ||--o{ EMPLACEMENT : contains
    LOT ||--o{ STOCK : occupies
    EMPLACEMENT ||--o{ STOCK : holds
    LOT ||--o{ MOUVEMENT_STOCK : traces
    EMPLACEMENT o|--o{ MOUVEMENT_STOCK : source
    EMPLACEMENT o|--o{ MOUVEMENT_STOCK : destination
    ARTICLE {
        bigint id PK
        bigint client_id FK
        bigint famille_id FK
        string reference
        string classe_danger
        datetime archive_le
    }
    LOT {
        bigint id PK
        bigint article_id FK
        string numero
        date dluo
        string origine
    }
    STOCK {
        bigint id PK
        bigint lot_id FK
        bigint emplacement_id FK
        int quantite
        int reservee
        bigint version
    }
    EMPLACEMENT {
        bigint id PK
        bigint allee_id FK
        string code
        string type_emplacement
        bigint capacite_mm3
        bigint capacite_g
        boolean bloque
    }
```

### How to read the stock balance

Suppose client A owns article X. Lot L1 occupies two locations, and one of those locations also holds L2.

| Lot | DLUO | Location | Physical | Reserved | Available |
|---|---|---|---:|---:|---:|
| L1 | 2028-01-10 | 01 | 5 | 2 | 3 |
| L1 | 2028-01-10 | 02 | 2 | 0 | 2 |
| L2 | 2028-03-20 | 01 | 1 | 0 | 1 |

For a four-unit order before either expiry, take three units from L1 at 01 and one from L1 at 02 if both locations are eligible. Reserving increments only `reservee`. Picking reserved goods reduces both counters. A cancellation releases only the reservation.

- **Ownership** follows stock → lot → article → client. A reference is unique per client. Prevent ownership changes once lots exist in the future service. Always scope queries by authenticated client or permitted warehouse.
- **FEFO** uses the earliest eligible DLUO, then lot ID and location ID for stable ordering. Assume undated lots are nonperishable and sort them last. Exclude blocked locations, customs holds and expired lots. Check expiry again at shipment.
- **Quantities** assume indivisible units. Dimensions are millimetres and mass is grams. Use decimal arithmetic for volume products to avoid integer overflow.
- **History** records confirmed inbound, outbound and transfer events. The source is required for outbound, the destination for inbound, and both must differ for transfers. Post corrections as new movements. Persist balances and movements together in one JTA transaction. Inventory anomalies come from the inventory service.
- **Documents** store metadata and a generated storage key. The upload service must inspect actual bytes, enforce the size limit and keep files outside the web root. Add delivery and dispute document associations with their modules.

## Receiving (V4), outbound orders (V5) and reservations (V6)

[V4](../backend/src/main/resources/db/migration/V4__receptions.sql) links expected lots to a client and warehouse. The operator must have receiving duties at that warehouse. Preview does not reserve capacity. Confirmation locks the receipt and rechecks ownership, contract limits, weight and volume before updating stock and writing one inbound movement per line and location in the same transaction. A fully rejected delivery closes without a movement. Dock appointments are planned.

[V5](../backend/src/main/resources/db/migration/V5__outbound_orders.sql) stores one fulfillment warehouse, client and submitting user per order. A unique review UUID prevents duplicate insertion. Each line links to a distinct active article belonging to the client and snapshots its reference and designation. The order embeds the delivery address and carrier name. The service checks the local unpaid invoice count at selection and locks it for the submission transaction. Missing billing status blocks creation. The initial status is `EN_ATTENTE_RESERVATION` and no stock changes occur in F-07.

[V6](../backend/src/main/resources/db/migration/V6__reservations.sql) links each order line to its allocated stock rows. The client requests a whole-order hold. The service locks the owned order, articles and eligible stock in a consistent ID order before applying FEFO. It skips expired, blocked and SOUS_DOUANE stock. A DLUO equal to today's date remains eligible. Shortages leave the order pending. The reservation rows remain as history after release.

- `RESERVEE` holds all lines for 24 hours from reservation.
- `VALIDEE` retains the allocation for picking. Validation rechecks eligibility and the deadline.
- `ANNULEE` releases each allocation once on cancellation or timeout. The timer processes up to 200 overdue orders per minute in separate transactions. It locks and rechecks each order before releasing it. A transactional JMS message triggers waiting-list reassignment.

```mermaid
erDiagram
    ENTREPOT ||--o{ QUAI : has
    QUAI ||--o{ RENDEZ_VOUS : schedules
    RENDEZ_VOUS o|--o| RECEPTION : precedes
    ENTREPOT ||--o{ RECEPTION : receives
    CLIENT ||--o{ RECEPTION : owns
    RECEPTION ||--|{ LIGNE_RECEPTION : details
    LOT ||--o{ LIGNE_RECEPTION : received
    LIGNE_RECEPTION o|--o{ MOUVEMENT_STOCK : posts
    CLIENT ||--o| SOLDE_CLIENT : has
    UTILISATEUR ||--o{ COMMANDE_SORTIE : submits
    CLIENT ||--o{ COMMANDE_SORTIE : places
    ENTREPOT ||--o{ COMMANDE_SORTIE : fulfills
    COMMANDE_SORTIE ||--|{ LIGNE_COMMANDE : contains
    ARTICLE ||--o{ LIGNE_COMMANDE : requested
    %% Waiting orders use commande_sortie.attente_le and the existing order lines.
    LIGNE_COMMANDE ||--o{ RESERVATION : allocates
    STOCK ||--o{ RESERVATION : supplies
    RESERVATION ||--o{ PRELEVEMENT : picked
    VAGUE ||--o{ PRELEVEMENT : groups
    UTILISATEUR ||--o{ VAGUE : assigned
    COMMANDE_SORTIE ||--o{ EXPEDITION : ships
    EXPEDITION ||--|{ COLIS : contains
    COLIS ||--|{ LIGNE_COLIS : packs
    PRELEVEMENT ||--o{ LIGNE_COLIS : packed
```

Assume one fulfillment warehouse per order. Check that every line belongs to its parent client, every allocation matches the requested article and warehouse, and packed quantities match picks. Model the delivery address as an embedded snapshot. Keep carrier and tracking details on the shipment.

## Access and accountability · V2 and planned extensions

```mermaid
erDiagram
    CLIENT o|--o{ UTILISATEUR : represents
    UTILISATEUR }o--o{ ENTREPOT : assigned
    ENTREPOT ||--o{ DELEGATION : scopes
    UTILISATEUR ||--o{ DELEGATION : grants
    UTILISATEUR ||--o{ DELEGATION : receives
    UTILISATEUR ||--o{ EVENEMENT_AUDIT : performs
```

Map Keycloak subjects to unique local users. Keep roles in Keycloak. Use a join table for permanent assignments and separate dated delegations between distinct managers lasting 1–30 days. Preserve actor snapshots even after account deactivation.

### Implemented JPA mappings

The [domain package](../backend/src/main/java/ma/upf/j2ee/backend/domain) contains 16 entities, including the abstract movement root and its three concrete subtypes. The two mapped superclasses and embedded dimensions are excluded from that count.

| Mapping | Usage |
|---|---|
| One-to-one | `Client.souscrire` creates a contract sharing the client primary key through `@MapsId`. |
| One-to-many | Client → articles → lots and warehouse → zones → aisles → locations. Constructors update inverse collections. |
| Many-to-many | `Utilisateur.affecter` records permanent assignments in `affectation_entrepot`. The user stores a Keycloak subject and optional client link. Authorization remains a service responsibility. |
| Association entity | Stock links a lot and a location with physical and reserved counts. `@Version` prevents stale balance updates. |
| Inheritance | Entree, Sortie and Transfert share `mouvement_stock` with discriminator `type_mouvement`. |
| Value and lifecycle | Article embeds Dimensions. DocumentArticle and MouvementStock set timestamps in `@PrePersist`. |

Persist parents before children explicitly. Associations have no cascading deletes. Query `Article.parReference` with clientId and reference, or `MouvementStock.historique` with clientId and articleId. Resolve the permitted client from the authenticated context before invoking either query.

## Ownership across services · planned

Each service owns its storage. Exchange IDs and events through APIs and messaging. No foreign keys across databases.

| Database | Relationships and integration |
|---|---|
| stockpro_procurement | Supplier ↔ article through catalog entries. Supplier → purchase orders → lines → deliveries. Consume availability changes by article for reorder proposals. |
| stockpro_inventory | Count → count lines → anomalies → state changes. Reference location and lot IDs. Request blocks and adjustments from core. |
| stockpro_billing | Client ID → invoices → lines, payments and credit notes. Customs case → SOAP attempts. Feed unpaid counts and clearance results back to core. |
| stockpro_notifications (MongoDB) | Store notification documents by recipient subject and event ID, including channel, delivery status and read timestamp. |

## Business rules still requiring implementation

| PDF | Transaction or workflow |
|---|---|
| RM-01 | Expire unconfirmed orders after 24 h. Release allocations and offer stock to the oldest waiting line for 4 h. Retry promotion on receipt and expiry. |
| RM-02 | Compare measured and theoretical package mass and check the supplied hazard matrix. Block above 5% deviation or incompatibility. Require manager justification and notify client on override. |
| RM-03 | Track monthly customs credit per client. Keep goods under customs hold during SOAP failure and schedule retry. |
| RM-04 | Propose maximum minus available below reorder point. Recheck DLUO before shipping. |
| RM-05 | Block affected locations and alert managers by email and in real time within a minute for value variance above 2% or cold-zone excursions. |
| RM-06 | Lock the contract and affected locations in consistent order. Sum mass and volume across all lots and count distinct occupied locations per client. Enforce two active waves per picker and block orders above two unpaid invoices. |
| RM-07 | Update versioned balances atomically. Recheck availability on conflict. Test two competing transactions on the last unit. |
| RM-08 | Audit reads and writes of movements, inventory adjustments and customs cases in their owning services. Record actor, action, entity, timestamp and IP. Give runtime roles insert-only audit access. The movement trigger alone does not implement auditing. |

## Reproduce the schema check

Run `cd backend && ./mvnw verify` with Docker running. DomainIT loads [V1](../backend/src/main/resources/db/migration/V1__warehouse_core.sql) and [V2](../backend/src/main/resources/db/migration/V2__warehouse_assignments.sql) plus V3 through V6 into disposable PostgreSQL 16, validates the mappings and tests competing reservations. The application does not yet run migrations automatically.

To initialize a **fresh** local core database once, run from the repository root after starting Compose.

```sh
cat backend/src/main/resources/db/migration/V{1,2,3,4,5,6}__*.sql | docker compose exec -T postgres sh -c 'psql -X -v ON_ERROR_STOP=1 -1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -'
```

Apply only missing migrations in version order on existing databases.

### Waiting list (F-09)

[V7](../backend/src/main/resources/db/migration/V7__waitlist.sql) adds `attente_le` and a partial FIFO index. `EN_LISTE_ATTENTE` orders hold no stock. Their lines define the articles on which they take priority, scoped to the same client and warehouse. Ties use the order id. A blocked basket keeps priority on its articles while unrelated orders can proceed.

Direct reservations and promotions serialize on the client row. A receipt or release publishes a JMS event in its transaction. The consumer rechecks the queue under lock and allocates whole baskets using FEFO. A promoted order retains `attente_le`, enters `RESERVEE` and expires after four hours. Replayed events skip orders already served.

### Dock schedule (F-10)

[V8](../backend/src/main/resources/db/migration/V8__dock_schedule.sql) adds an optional booking to each reception. Dock codes are normalized to uppercase within a warehouse. Booking times are stored as instants and displayed in Africa/Casablanca. The warehouse row serializes new bookings and edits. Two open appointments conflict if they share a dock and each starts before the other ends.

A reminder worker locks the receipt and rechecks its slot, completion and send status before SMTP submission. It writes `rappel_envoye` on success. SMTP is outside the database transaction, so a failure after SMTP acceptance but before commit can cause a duplicate on retry.

### Picking waves (F-11)

[V9](../backend/src/main/resources/db/migration/V9__picking.sql) links orders to a warehouse wave and each picked reservation to a unique stock movement. The manager locks the picker before checking the two-wave limit and locks the selected orders by id. Only validated orders from that warehouse enter `EN_PREPARATION`.

The assigned picker confirms a full allocation. The wave and stock row are locked in the transaction. The movement, balance updates and order transition to `PREPAREE` commit together. Duplicate confirmations return HTTP 409. Picking reduces both balances equally, leaving available units unchanged.

### Packing (F-12)

[V10](../backend/src/main/resources/db/migration/V10__packing.sql) stores each parcel in `colis` with its expected and measured weight, operator, time and any reason for a hold. `contenu_colis` snapshots the quantities, unit weights and hazard classes from the order lines at inspection. The order lock prevents duplicate submissions and serializes releases. Packing creates no additional stock movement.

The instructor’s compatibility matrix is external to this repository. Import reviewed pairs into `compatibilite_danger(classe_a, classe_b, compatible)`. Use trimmed uppercase catalog class names and one row per unordered pair. A false value means incompatible. Only an explicit true value permits a mix of different named classes without review. A missing mixed pair blocks the parcel as unverified. Empty classes are ignored. A single class does not require a mixed-class rule.

For a reviewed UTF-8 CSV with this header, use psql against the intended database.

```sql
\copy compatibilite_danger(classe_a,classe_b,compatible) FROM 'compatibility.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')
```

A blocked order stays in `COLIS_BLOQUE` until every blocked parcel has a manager, timestamp and nonblank justification. A JMS message per release triggers an idempotent update to `alerte_le`. The client order API returns only the parcel id and notification timestamp. Passed or fully released orders enter `COLISEE`.

### Shipments (F-13)

[V11](../backend/src/main/resources/db/migration/V11__shipments.sql) stores one departure per order in `expedition`. Its primary key references the order. The actual carrier and tracking number form a case-insensitive unique pair. The database records the timestamp and the server supplies the manager’s user id. The requested carrier remains on `commande_sortie`.

The manager’s `POST /api/v1/shipments/{order}/depart` locks the order, checks warehouse assignment, requires `COLISEE` and rechecks that the shipment has parcels and none are held. The insert and transition to `EXPEDIEE` commit together. Duplicate submissions return HTTP 409. Picking already updated the balances, so shipping creates no stock movement.

`GET /api/v1/shipments/ready` is restricted to the manager’s warehouses. `GET /api/v1/shipments?page=0&q=...` returns departures for the current client or managed warehouses. The client order summary preserves packing alerts and adds the shipment details.

### Suppliers and purchase catalogs (F-15)

The [procurement schema](../procurement-svc/src/main/resources/schema.sql) belongs to the Spring service in the separate PostgreSQL database `stockpro_procurement`. Each supplier has a unique normalized code. Each catalog SKU is unique within its supplier, including archived rows. Prices use `numeric(14,4)` and are returned as decimal strings. Minimum quantity is positive and lead time may be zero. Writes use a version predicate. Creating or updating an offer locks the supplier for share until commit to prevent a concurrent archive from bypassing the active check.

WildFly exposes `GET` and `POST` on `/api/v1/procurement/suppliers` and `/api/v1/procurement/suppliers/{supplier}/offers`. Append `/{id}` for a full `PUT` with the last known version. Set `active=false` to archive. Lists support `q`, `active` and a zero-based `page` of ten records. Conflicting identifiers or stale edits produce HTTP 409.

The optional article link stores a core identifier plus a reference and client name captured by WildFly from an active article at save time. Search via `GET /api/v1/procurement/articles?q=...&page=0`. No cross-database join or stock update is required. Core edits do not rewrite historical snapshots. Remove or replace a link to an archived article before saving again.

### Purchase orders and supplier delivery history (F-16, F-18)

`purchase_order` stores the supplier snapshot, order and expected dates, one order currency, total, and lifecycle (`ORDERED`, `PARTIALLY_RECEIVED`, `RECEIVED`). `purchase_order_line` snapshots the selected offer's SKU, description, article link, price and ordered quantity so later catalog edits do not rewrite order history. A supplier order uses active offers only, rejects duplicate lines, enforces each offer's minimum quantity, and accepts a single currency per order. Expected delivery is the order date plus the largest lead time among its lines.

`purchase_delivery` and `purchase_delivery_line` retain each received reference, date and per-line quantity. Delivery updates lock the order and refuse quantities above the outstanding amount. An order becomes `RECEIVED` only after every line is complete. The list and detail endpoints calculate actual lead days and days against the expected date after completion. Delivery records do not adjust core stock; that integration belongs to the inventory service.

WildFly exposes `GET`/`POST /api/v1/procurement/purchase-orders`, `GET /api/v1/procurement/purchase-orders/{id}`, and `POST /api/v1/procurement/purchase-orders/{id}/deliveries` to the `ACHETEUR` role. Lists accept `q`, `status` and a zero-based `page` of ten orders. The Spring service enforces the same client-credentials role as supplier catalog operations.
