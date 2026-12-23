CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    role INTEGER NOT NULL CHECK (role IN (1, 2, 3, 4)),
    address VARCHAR(500),
    latitude DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT users_normalized_email CHECK (email = lower(btrim(email)))
);

CREATE TABLE login_info (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES users(id),
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE restaurant_profiles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES users(id),
    restaurant_name VARCHAR(200) NOT NULL,
    description VARCHAR(1000)
);

CREATE TABLE rider_profiles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES users(id),
    capacity INTEGER NOT NULL DEFAULT 2 CHECK (capacity > 0),
    available BOOLEAN NOT NULL DEFAULT TRUE
);
