create table if not exists supplier (
    id bigint generated always as identity primary key,
    code varchar(40) not null unique,
    name varchar(150) not null,
    email varchar(254),
    phone varchar(40),
    address varchar(300),
    active boolean not null default true,
    version bigint not null default 0
);

create table if not exists catalog_offer (
    id bigint generated always as identity primary key,
    supplier_id bigint not null references supplier(id),
    sku varchar(60) not null,
    designation varchar(180) not null,
    article_id bigint,
    article_reference text,
    client_name text,
    unit_price numeric(14,4) not null check (unit_price > 0),
    currency varchar(3) not null,
    min_quantity integer not null check (min_quantity > 0),
    lead_days integer not null check (lead_days >= 0),
    active boolean not null default true,
    version bigint not null default 0,
    unique (supplier_id, sku),
    check ((article_id is null and article_reference is null and client_name is null)
        or (article_id > 0 and article_id is not null and article_reference is not null and client_name is not null))
);

create table if not exists purchase_order (
    id bigint generated always as identity primary key,
    order_number varchar(24) unique,
    supplier_id bigint not null references supplier(id),
    supplier_code varchar(40) not null,
    supplier_name varchar(150) not null,
    status varchar(24) not null check (status in ('ORDERED','PARTIALLY_RECEIVED','RECEIVED')),
    placed_at date not null,
    expected_delivery_at date not null,
    delivered_at date,
    currency varchar(3) not null check (currency in ('MAD','EUR','USD')),
    total_amount numeric(16,4) not null check (total_amount > 0),
    check ((status = 'RECEIVED') = (delivered_at is not null))
);

create index if not exists purchase_order_history on purchase_order(placed_at desc, id desc);
create index if not exists purchase_order_supplier on purchase_order(supplier_id, placed_at desc);

create table if not exists purchase_order_line (
    id bigint generated always as identity primary key,
    order_id bigint not null references purchase_order(id),
    offer_id bigint not null references catalog_offer(id),
    sku varchar(60) not null,
    designation varchar(180) not null,
    article_id bigint,
    article_reference text,
    client_name text,
    quantity integer not null check (quantity > 0),
    received_quantity integer not null default 0 check (received_quantity >= 0),
    unit_price numeric(14,4) not null check (unit_price > 0),
    currency varchar(3) not null check (currency in ('MAD','EUR','USD')),
    unique(order_id, offer_id),
    check (received_quantity <= quantity),
    check ((article_id is null and article_reference is null and client_name is null)
        or (article_id > 0 and article_id is not null and article_reference is not null and client_name is not null))
);

create table if not exists purchase_delivery (
    id bigint generated always as identity primary key,
    order_id bigint not null references purchase_order(id),
    reference varchar(80) not null,
    received_at date not null,
    unique(order_id, reference)
);

create table if not exists purchase_delivery_line (
    delivery_id bigint not null references purchase_delivery(id),
    purchase_order_line_id bigint not null references purchase_order_line(id),
    quantity integer not null check (quantity > 0),
    primary key(delivery_id, purchase_order_line_id)
);
