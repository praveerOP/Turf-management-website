-- btree_gist lets a GiST exclusion constraint combine "=" on turf_id with "&&" (overlap) on a time range.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE turf (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(100)  NOT NULL,
    sport          VARCHAR(30)   NOT NULL,
    size           VARCHAR(20)   NOT NULL,
    price_per_hour NUMERIC(10, 2) NOT NULL CHECK (price_per_hour > 0),
    description    VARCHAR(500),
    active         BOOLEAN       NOT NULL DEFAULT TRUE
);

CREATE TABLE booking (
    id             UUID PRIMARY KEY,
    turf_id        BIGINT        NOT NULL REFERENCES turf (id),
    customer_name  VARCHAR(100)  NOT NULL,
    customer_email VARCHAR(254)  NOT NULL,
    customer_phone VARCHAR(20)   NOT NULL,
    start_time     TIMESTAMP     NOT NULL,
    end_time       TIMESTAMP     NOT NULL,
    hours          INT           NOT NULL CHECK (hours > 0),
    price_per_hour NUMERIC(10, 2) NOT NULL,
    total_amount   NUMERIC(10, 2) NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    cancelled_at   TIMESTAMPTZ,
    CHECK (end_time > start_time),
    -- Last line of defence against double booking: two CONFIRMED bookings of the same turf
    -- can never have overlapping [start, end) ranges, whatever the application layer does.
    CONSTRAINT booking_no_overlap EXCLUDE USING gist (
        turf_id WITH =,
        tsrange(start_time, end_time, '[)') WITH &&
    ) WHERE (status = 'CONFIRMED')
);

CREATE INDEX idx_booking_turf_start ON booking (turf_id, start_time);
CREATE INDEX idx_booking_email ON booking (customer_email);

CREATE TABLE equipment (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(100)  NOT NULL,
    category    VARCHAR(30)   NOT NULL,
    description VARCHAR(500),
    price       NUMERIC(10, 2) NOT NULL CHECK (price > 0),
    stock       INT           NOT NULL CHECK (stock >= 0)
);

CREATE TABLE customer_order (
    id             UUID PRIMARY KEY,
    customer_name  VARCHAR(100)  NOT NULL,
    customer_email VARCHAR(254)  NOT NULL,
    customer_phone VARCHAR(20)   NOT NULL,
    subtotal       NUMERIC(10, 2) NOT NULL,
    tax            NUMERIC(10, 2) NOT NULL,
    total_amount   NUMERIC(10, 2) NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL
);

CREATE INDEX idx_order_email ON customer_order (customer_email);

CREATE TABLE order_item (
    id             BIGSERIAL PRIMARY KEY,
    order_id       UUID          NOT NULL REFERENCES customer_order (id) ON DELETE CASCADE,
    equipment_id   BIGINT        NOT NULL REFERENCES equipment (id),
    equipment_name VARCHAR(100)  NOT NULL,
    quantity       INT           NOT NULL CHECK (quantity > 0),
    unit_price     NUMERIC(10, 2) NOT NULL,
    line_total     NUMERIC(10, 2) NOT NULL
);

CREATE INDEX idx_order_item_order ON order_item (order_id);
