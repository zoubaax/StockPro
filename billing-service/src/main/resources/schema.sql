CREATE TABLE IF NOT EXISTS recurring_charge (
    id bigserial PRIMARY KEY,
    client_id bigint NOT NULL CHECK (client_id > 0),
    description varchar(200) NOT NULL CHECK (length(trim(description)) > 0),
    amount numeric(12,2) NOT NULL CHECK (amount > 0),
    currency varchar(3) NOT NULL DEFAULT 'MAD' CHECK (currency = 'MAD'),
    active boolean NOT NULL DEFAULT true,
    created_by varchar(255) NOT NULL CHECK (length(trim(created_by)) > 0),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS recurring_charge_client ON recurring_charge(client_id, active, id);

CREATE TABLE IF NOT EXISTS invoice (
    id uuid PRIMARY KEY,
    client_id bigint NOT NULL CHECK (client_id > 0),
    period_start date NOT NULL,
    period_end date NOT NULL,
    issued_at timestamptz NOT NULL,
    due_at date NOT NULL,
    currency varchar(3) NOT NULL DEFAULT 'MAD' CHECK (currency = 'MAD'),
    total_amount numeric(12,2) NOT NULL CHECK (total_amount >= 0),
    paid_amount numeric(12,2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0 AND paid_amount <= total_amount),
    status varchar(24) NOT NULL CHECK (status IN ('ISSUED','PARTIALLY_PAID','PAID','OVERDUE')),
    UNIQUE(client_id, period_start),
    CHECK (period_start <= period_end)
);
CREATE INDEX IF NOT EXISTS invoice_client_period ON invoice(client_id, period_start DESC);

CREATE TABLE IF NOT EXISTS invoice_line (
    id bigserial PRIMARY KEY,
    invoice_id uuid NOT NULL REFERENCES invoice(id),
    description varchar(240) NOT NULL,
    amount numeric(12,2) NOT NULL CHECK (amount >= 0),
    currency varchar(3) NOT NULL DEFAULT 'MAD' CHECK (currency = 'MAD')
);
CREATE INDEX IF NOT EXISTS invoice_line_invoice ON invoice_line(invoice_id, id);

CREATE TABLE IF NOT EXISTS payment (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL REFERENCES invoice(id),
    amount numeric(12,2) NOT NULL CHECK (amount > 0),
    reference varchar(120) NOT NULL CHECK (length(trim(reference)) > 0),
    recorded_by varchar(255) NOT NULL CHECK (length(trim(recorded_by)) > 0),
    paid_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS payment_invoice_time ON payment(invoice_id, paid_at DESC);

CREATE TABLE IF NOT EXISTS customs_case (
    id uuid PRIMARY KEY,
    client_id bigint NOT NULL CHECK (client_id > 0),
    nomenclature_code varchar(10) NOT NULL,
    origin_country varchar(2) NOT NULL,
    customs_value_mad numeric(12,2) NOT NULL CHECK (customs_value_mad > 0),
    duty_mad numeric(12,2),
    vat_mad numeric(12,2),
    service_fee_mad numeric(12,2),
    total_taxes_mad numeric(12,2),
    invoiced_invoice_id uuid REFERENCES invoice(id),
    status varchar(24) NOT NULL CHECK (status IN ('EN_ATTENTE_DOUANE','CALCULEE','FACTUREE')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error varchar(500),
    created_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS customs_case_client_time ON customs_case(client_id, created_at DESC);
CREATE INDEX IF NOT EXISTS customs_case_retry ON customs_case(updated_at) WHERE status='EN_ATTENTE_DOUANE';
ALTER TABLE customs_case ADD COLUMN IF NOT EXISTS invoiced_invoice_id uuid REFERENCES invoice(id);

ALTER TABLE invoice ADD COLUMN IF NOT EXISTS credited_amount numeric(12,2) NOT NULL DEFAULT 0
    CHECK (credited_amount >= 0 AND credited_amount + paid_amount <= total_amount);
ALTER TABLE payment ADD COLUMN IF NOT EXISTS method varchar(24) NOT NULL DEFAULT 'LEGACY'
    CHECK (method IN ('LEGACY','BANK_TRANSFER','DIRECT_DEBIT','SIMULATED_CARD'));
CREATE TABLE IF NOT EXISTS credit_note (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL REFERENCES invoice(id),
    amount numeric(12,2) NOT NULL CHECK (amount > 0),
    reason varchar(120) NOT NULL CHECK (length(trim(reason)) > 0),
    recorded_by varchar(255) NOT NULL,
    issued_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS credit_note_invoice ON credit_note(invoice_id, issued_at);
