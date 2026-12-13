CREATE TABLE users (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL UNIQUE,
    password_hash text NOT NULL CHECK (btrim(password_hash) <> ''),
    name varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    role varchar(5) NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    created_at timestamptz NOT NULL,
    CONSTRAINT normalized_email CHECK (email <> '' AND email = lower(email) AND email !~ '[[:space:]]')
);

CREATE TABLE events (
    id uuid PRIMARY KEY,
    event_code varchar(30) NOT NULL UNIQUE CHECK (event_code ~ '^[A-Z0-9-]{3,30}$'),
    name varchar(150) NOT NULL CHECK (btrim(name) <> ''),
    venue varchar(150) NOT NULL CHECK (btrim(venue) <> ''),
    category varchar(50) NOT NULL,
    starts_at timestamptz NOT NULL,
    ticket_price numeric(12,2) NOT NULL CHECK (ticket_price BETWEEN 0 AND 1000000),
    total_seats integer NOT NULL CHECK (total_seats BETWEEN 0 AND 100000),
    seats_available integer NOT NULL CHECK (seats_available BETWEEN 0 AND total_seats),
    deleted_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT normalized_category CHECK (category <> '' AND category = upper(btrim(category)))
);

CREATE INDEX events_starts_at_idx ON events (starts_at);

CREATE TABLE bookings (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES events (id) ON DELETE RESTRICT,
    tickets integer NOT NULL CHECK (tickets BETWEEN 1 AND 100000),
    unit_price numeric(12,2) NOT NULL CHECK (unit_price BETWEEN 0 AND 1000000),
    total_price numeric(14,2) NOT NULL,
    status varchar(9) NOT NULL,
    booked_at timestamptz NOT NULL,
    cancelled_at timestamptz,
    CONSTRAINT exact_booking_total CHECK (total_price = unit_price * tickets),
    CONSTRAINT valid_booking_status CHECK (
        (status = 'CONFIRMED' AND cancelled_at IS NULL) OR
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL AND cancelled_at >= booked_at)
    )
);

CREATE INDEX bookings_user_history_idx ON bookings (user_id, booked_at DESC);
CREATE INDEX bookings_event_idx ON bookings (event_id);
