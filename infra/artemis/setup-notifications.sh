#!/bin/sh
set -eu

create_queue() {
    /opt/artemis/bin/artemis queue create --url tcp://artemis:61616 \
        --user "$ARTEMIS_USER" --password "$ARTEMIS_PASSWORD" \
        --silent --durable --preserve-on-no-consumers --auto-create-address "$@"
}

for attempt in $(seq 1 20); do
    if create_queue --address stockpro.business-events --name stockpro.notification-events --multicast &&
       create_queue --address stockpro.notification-refresh --name stockpro.notification-refresh --anycast; then
        exit 0
    fi
    sleep 2
done
exit 1
