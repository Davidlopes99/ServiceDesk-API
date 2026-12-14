CREATE TABLE comments (
    id uuid PRIMARY KEY,
    ticket_id uuid NOT NULL REFERENCES tickets (id) ON DELETE RESTRICT,
    author_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    body varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT comments_body_not_blank CHECK (body ~ '[^[:space:]]'),
    CONSTRAINT comments_ticket_id_unique UNIQUE (ticket_id, id)
);

CREATE INDEX comments_ticket_created_idx ON comments (ticket_id, created_at, id);

ALTER TABLE ticket_events
    ADD COLUMN comment_id uuid,
    ADD CONSTRAINT ticket_events_comment_unique UNIQUE (comment_id),
    ADD CONSTRAINT ticket_events_comment_ticket_fk
        FOREIGN KEY (ticket_id, comment_id) REFERENCES comments (ticket_id, id) ON DELETE RESTRICT,
    DROP CONSTRAINT ticket_events_shape,
    ADD CONSTRAINT ticket_events_shape CHECK ((
        CASE kind
            WHEN 'CREATED' THEN comment_id IS NULL AND from_status IS NULL
                AND to_status = 'OPEN' AND assignee_id IS NULL
            WHEN 'ASSIGNED' THEN comment_id IS NULL AND from_status = 'OPEN'
                AND to_status = 'IN_PROGRESS' AND assignee_id IS NOT NULL
            WHEN 'STATUS_CHANGED' THEN comment_id IS NULL AND assignee_id IS NULL
                AND ((from_status = 'IN_PROGRESS' AND to_status = 'RESOLVED')
                  OR (from_status = 'RESOLVED' AND to_status = 'CLOSED'))
            WHEN 'COMMENT_ADDED' THEN comment_id IS NOT NULL AND from_status IS NULL
                AND to_status IS NULL AND assignee_id IS NULL
            ELSE FALSE
        END
    ) IS TRUE);
