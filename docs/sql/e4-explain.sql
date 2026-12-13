-- Rode somente em um PostgreSQL 17 descartável que já tenha V1 e V2.
BEGIN;

INSERT INTO users (id, email_normalized, display_name, password_hash, role)
SELECT md5('e4-owner-' || i)::uuid, 'e4-owner-' || i || '@example.invalid',
       'Solicitante fictício ' || i, 'fixture inativa', 'REQUESTER'
FROM generate_series(1, 200) AS i
UNION ALL
SELECT md5('e4-tech-' || i)::uuid, 'e4-tech-' || i || '@example.invalid',
       'Técnico fictício ' || i, 'fixture inativa', 'TECHNICIAN'
FROM generate_series(1, 20) AS i;

INSERT INTO tickets (id, requester_id, assignee_id, category_id, title, description, priority,
                     status, version, created_at, updated_at)
SELECT md5('e4-ticket-' || i)::uuid,
       md5('e4-owner-' || (1 + (i + i / 200) % 200))::uuid,
       CASE WHEN i % 10 <> 0 THEN md5('e4-tech-' || (1 + (i / 10) % 20))::uuid END,
       CASE i % 3
           WHEN 0 THEN '3f5a152d-60e1-4fb1-8ef9-3f206ab1082b'::uuid
           WHEN 1 THEN 'a13c1775-06fc-466e-9d0a-2bada0184a4c'::uuid
           ELSE 'c70d85fd-628c-43dc-9817-bd4034106050'::uuid
       END,
       CASE WHEN i % 13 = 0 THEN 'Falha de login ' ELSE 'Chamado rotineiro ' END || i,
       'Descrição fictícia para analisar o plano de consulta.',
       CASE (i / 3) % 3 WHEN 0 THEN 'HIGH' WHEN 1 THEN 'MEDIUM' ELSE 'LOW' END,
       CASE WHEN i % 10 = 0 THEN 'OPEN'
            WHEN i % 10 < 4 THEN 'IN_PROGRESS'
            WHEN i % 10 < 7 THEN 'RESOLVED' ELSE 'CLOSED' END,
       0, stamp, stamp
FROM generate_series(1, 40000) AS series(i)
CROSS JOIN LATERAL (SELECT timestamptz '2026-12-13 12:00:00+00' + (i / 2) * interval '1 second' AS stamp) AS times;

ANALYZE tickets;
SELECT 'Distribuição' AS scenario;
SELECT status, count(*) FROM tickets GROUP BY status ORDER BY status;

PREPARE e4_owner(uuid, integer, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE requester_id = $1 ORDER BY created_at DESC, id DESC OFFSET $2 ROWS FETCH FIRST $3 ROWS ONLY;

PREPARE e4_owner_count(uuid) AS
SELECT count(id) FROM tickets WHERE requester_id = $1;

PREPARE e4_assigned(uuid, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE assignee_id = $1 ORDER BY created_at DESC, id DESC FETCH FIRST $2 ROWS ONLY;

PREPARE e4_queue(varchar, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE assignee_id IS NULL AND status = $1 ORDER BY created_at DESC, id DESC FETCH FIRST $2 ROWS ONLY;

PREPARE e4_tech(uuid, varchar, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE assignee_id = $1 OR (assignee_id IS NULL AND status = $2)
ORDER BY created_at DESC, id DESC FETCH FIRST $3 ROWS ONLY;

PREPARE e4_admin(integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets ORDER BY created_at DESC, id DESC FETCH FIRST $1 ROWS ONLY;

PREPARE e4_combined(uuid, varchar, uuid, varchar, varchar, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE requester_id = $1 AND status = $2 AND category_id = $3 AND priority = $4
    AND (title COLLATE pg_c_utf8) ILIKE $5 ESCAPE '!'
ORDER BY created_at DESC, id DESC FETCH FIRST $6 ROWS ONLY;

PREPARE e4_text(varchar, integer) AS
SELECT id, title, priority, status, category_id, requester_id, assignee_id, created_at, updated_at
FROM tickets WHERE (title COLLATE pg_c_utf8) ILIKE $1 ESCAPE '!'
ORDER BY created_at DESC, id DESC FETCH FIRST $2 ROWS ONLY;

PREPARE e4_text_count(varchar) AS
SELECT count(id) FROM tickets WHERE (title COLLATE pg_c_utf8) ILIKE $1 ESCAPE '!';

SELECT 'Solicitante, dados' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_owner(md5('e4-owner-11')::uuid, 0, 20);
SELECT 'Solicitante, contagem' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_owner_count(md5('e4-owner-11')::uuid);
SELECT 'Atribuídos ao técnico, ramo isolado' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_assigned(md5('e4-tech-7')::uuid, 20);
SELECT 'Fila aberta, ramo isolado' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_queue('OPEN', 20);
SELECT 'Técnico, visibilidade completa' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_tech(md5('e4-tech-7')::uuid, 'OPEN', 20);
SELECT 'Administrador, sem filtros' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_admin(20);
SELECT 'Solicitante, filtros combinados' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_combined(md5('e4-owner-176')::uuid, 'OPEN',
    '3f5a152d-60e1-4fb1-8ef9-3f206ab1082b', 'HIGH', '%login%', 20);
SELECT 'Administrador, busca no título' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_text('%login%', 20);
SELECT 'Administrador, contagem da busca' AS scenario;
EXPLAIN (ANALYZE, BUFFERS) EXECUTE e4_text_count('%login%');

ROLLBACK;
