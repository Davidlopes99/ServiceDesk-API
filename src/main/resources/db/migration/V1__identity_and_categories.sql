CREATE TABLE users (
    id uuid PRIMARY KEY,
    email_normalized varchar(254) NOT NULL,
    display_name varchar(80) NOT NULL,
    password_hash varchar(255) NOT NULL,
    role varchar(16) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT users_email_unique UNIQUE (email_normalized),
    CONSTRAINT users_email_normalized CHECK (
        email_normalized <> '' AND email_normalized = lower(btrim(email_normalized))
    ),
    CONSTRAINT users_display_name_nonblank CHECK (btrim(display_name) <> ''),
    CONSTRAINT users_password_hash_nonblank CHECK (btrim(password_hash) <> ''),
    CONSTRAINT users_role_valid CHECK (role IN ('REQUESTER', 'TECHNICIAN', 'ADMIN'))
);

CREATE TABLE categories (
    id uuid PRIMARY KEY,
    slug varchar(48) NOT NULL,
    name varchar(80) NOT NULL,
    CONSTRAINT categories_slug_unique UNIQUE (slug),
    CONSTRAINT categories_slug_valid CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT categories_name_nonblank CHECK (btrim(name) <> '')
);

INSERT INTO categories (id, slug, name) VALUES
    ('3f5a152d-60e1-4fb1-8ef9-3f206ab1082b', 'acesso', 'Acesso'),
    ('a13c1775-06fc-466e-9d0a-2bada0184a4c', 'equipamento', 'Equipamento'),
    ('c70d85fd-628c-43dc-9817-bd4034106050', 'software', 'Software');
