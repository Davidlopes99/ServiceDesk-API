CREATE TABLE tickets (
    id uuid PRIMARY KEY,
    requester_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    assignee_id uuid REFERENCES users (id) ON DELETE RESTRICT,
    category_id uuid NOT NULL REFERENCES categories (id) ON DELETE RESTRICT,
    title varchar(120) NOT NULL,
    description varchar(4000) NOT NULL,
    priority varchar(8) NOT NULL,
    status varchar(16) NOT NULL,
    version bigint NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT tickets_title_minimum CHECK (char_length(btrim(title)) >= 5),
    CONSTRAINT tickets_description_minimum CHECK (char_length(btrim(description)) >= 10),
    CONSTRAINT tickets_priority_valid CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT tickets_status_valid CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    CONSTRAINT tickets_assignee_matches_status CHECK ((status = 'OPEN') = (assignee_id IS NULL)),
    CONSTRAINT tickets_version_valid CHECK (version >= 0),
    CONSTRAINT tickets_timestamp_order CHECK (updated_at >= created_at)
);

CREATE TABLE ticket_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id uuid NOT NULL REFERENCES tickets (id) ON DELETE RESTRICT,
    actor_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    kind varchar(24) NOT NULL,
    from_status varchar(16),
    to_status varchar(16),
    assignee_id uuid REFERENCES users (id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL,
    CONSTRAINT ticket_events_shape CHECK (
        (kind = 'CREATED' AND from_status IS NULL AND to_status IS NOT NULL
            AND to_status = 'OPEN' AND assignee_id IS NULL)
        OR (kind = 'ASSIGNED' AND from_status IS NOT NULL AND from_status = 'OPEN'
            AND to_status IS NOT NULL AND to_status = 'IN_PROGRESS' AND assignee_id IS NOT NULL)
        OR (kind = 'STATUS_CHANGED' AND from_status IS NOT NULL AND to_status IS NOT NULL AND assignee_id IS NULL
            AND ((from_status = 'IN_PROGRESS' AND to_status = 'RESOLVED')
                 OR (from_status = 'RESOLVED' AND to_status = 'CLOSED')))
    )
);

CREATE INDEX tickets_requester_created_idx ON tickets (requester_id, created_at DESC, id DESC);
CREATE INDEX tickets_assignee_created_idx ON tickets (assignee_id, created_at DESC, id DESC);
CREATE INDEX tickets_queue_created_idx ON tickets (created_at DESC, id DESC)
    WHERE assignee_id IS NULL AND status = 'OPEN';
CREATE INDEX tickets_created_idx ON tickets (created_at DESC, id DESC);
CREATE INDEX ticket_events_ticket_order_idx ON ticket_events (ticket_id, id);
