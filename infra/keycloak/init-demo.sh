#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
docker compose up -d --wait postgres keycloak mailhog procurement-db
{
    echo "SELECT to_regclass('public.client') IS NULL AS need_core, to_regclass('public.utilisateur') IS NULL AS need_users \\gset"
    echo '\if :need_core'
    cat backend/src/main/resources/db/migration/V1__warehouse_core.sql
    echo '\endif'
    echo '\if :need_users'
    cat backend/src/main/resources/db/migration/V2__warehouse_assignments.sql
    echo '\endif'
    cat backend/src/main/resources/db/migration/V3__article_history.sql
    cat backend/src/main/resources/db/migration/V4__receptions.sql
    cat backend/src/main/resources/db/migration/V5__outbound_orders.sql
    cat backend/src/main/resources/db/migration/V6__reservations.sql
    cat backend/src/main/resources/db/migration/V7__waitlist.sql
    cat backend/src/main/resources/db/migration/V8__dock_schedule.sql
    cat backend/src/main/resources/db/migration/V9__picking.sql
    cat backend/src/main/resources/db/migration/V10__packing.sql
    cat backend/src/main/resources/db/migration/V11__shipments.sql
    cat backend/src/main/resources/db/migration/V12__replenishment.sql
    cat backend/src/main/resources/db/migration/V13__audit_log.sql
    cat backend/src/main/resources/db/migration/V14__warehouse_delegation.sql
    cat backend/src/main/resources/db/migration/V15__customs_holds.sql
    cat backend/src/main/resources/db/migration/V16__notification_outbox.sql
    cat infra/keycloak/demo.sql infra/keycloak/receiving-demo.sql
} | docker compose exec -T postgres sh -c 'psql -X -v ON_ERROR_STOP=1 -1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -'
