# Notification history service

Uses the project Maven wrapper, Java 21 and Spring Boot; no separate Spring installation is needed.

Start locally from the repository root:

```sh
python3 infra/keycloak/init-procurement.py
docker compose up -d --build notification-svc
```

MongoDB data stays in the `notification-data` volume. MongoDB has no host port.
The API listens on localhost:8095. `/actuator/health` reports database health.

- `POST /api/v1/notifications`: publish `{eventId, recipient, title, message}`. Recipient is a Keycloak subject ID. Requires the core client token with `notification-svc` role `notifications.publish`. Repeated event/recipient pairs are idempotent; conflicting payloads return 409.
- `GET /api/v1/notifications?page=0&size=25`: own history, newest first; size is limited to 100.
- `PATCH /api/v1/notifications/{id}/read`: marks an owned notification as read; other recipients return 404.

History and read operations derive ownership from the validated token subject. This service is stateless and accepts Bearer tokens only. The dashboard proxy, business event publishers, email delivery and live updates are not connected yet.

## Artemis delivery

Compose provisions a durable multicast queue `stockpro.notification-events` on the
`stockpro.business-events` topic and an anycast queue `stockpro.notification-refresh`.
Start `notification-svc` with Compose before deploying the core WAR. WildFly uses its
Artemis client module and the existing `STOCKPRO_ARTEMIS_URL`, user and password
environment settings.

The core, inventory and billing databases insert outbox records in the same
transactions that save receptions, orders, shipments, parcel alerts, inventory
alerts, anomalies and invoices. WildFly drains the outboxes every five seconds
and removes each record after Artemis accepts the persistent message. Existing
notification IDs are preserved so replay after a crash does not duplicate history.
The notification service writes history, then commits the JMS acknowledgment
with its dashboard refresh signal. Malformed events go to the broker's `DLQ`
after redelivery attempts.

Apply `backend/src/main/resources/db/migration/V16__notification_outbox.sql` to an
existing core database before deploying the WAR. The demo bootstrap includes it.
Inventory and billing install their outboxes when they start. New writes create
outbox records and existing notification history remains available.
