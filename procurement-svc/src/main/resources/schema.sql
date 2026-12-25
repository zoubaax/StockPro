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
