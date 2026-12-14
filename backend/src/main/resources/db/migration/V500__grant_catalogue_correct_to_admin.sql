-- REQ-SEC-095: the Admin role holds CATALOGUE_CORRECT. role_permissions has no unique key, so the
-- row is inserted only when it is missing; a fresh database gets it from the role seeding.
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, 'CATALOGUE_CORRECT'
FROM role r
WHERE r.code = 'ADMIN'
  AND NOT EXISTS (SELECT 1
                  FROM role_permissions p
                  WHERE p.role_id = r.id
                    AND p.permission = 'CATALOGUE_CORRECT');
