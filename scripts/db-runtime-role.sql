-- Gives the backend's runtime role the data privileges on its owner role's objects (REQ-DATA-051).
-- As the superuser, after db-owner-migration.sql:
--   psql -v owner=<owner role> -v app=<runtime role> [-v mode=apply] -f -  (mode=report is read-only).
-- Prints status|kind|object|detail per outstanding item (pending, changed or foreign), then a summary.
-- Grants reach only the owner role's objects in public; what the runtime role owns is never moved.
\set ON_ERROR_STOP on
\set QUIET on
\set VERBOSITY terse
\pset footer off
\pset tuples_only on
\pset format unaligned
SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY;
SET search_path = pg_catalog, pg_temp;

\if :{?owner}
\else
  \warn 'usage: psql -v owner=<role> -v app=<role> [-v mode=report|apply] -f db-runtime-role.sql'
  DO $$ BEGIN RAISE EXCEPTION 'the psql variable owner is not set'; END $$;
\endif
\if :{?app}
\else
  \warn 'usage: psql -v owner=<role> -v app=<role> [-v mode=report|apply] -f db-runtime-role.sql'
  DO $$ BEGIN RAISE EXCEPTION 'the psql variable app is not set'; END $$;
\endif
\if :{?mode}
\else
  \set mode report
\endif

SELECT :'mode' IN ('report', 'apply') AS mode_known,
       :'mode' = 'apply' AS apply,
       :'app' <> '' AND :'app' NOT IN (:'owner', current_user) AS app_usable,
       EXISTS (SELECT FROM pg_roles WHERE rolname = current_user AND rolsuper) AS superuser_session,
       EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner' AND NOT rolsuper) AS owner_usable,
       EXISTS (SELECT FROM pg_roles WHERE rolname = :'app') AS role_exists \gset

\if :mode_known
\else
  DO $$ BEGIN RAISE EXCEPTION 'mode must be report or apply'; END $$;
\endif
\if :app_usable
\else
  DO $$ BEGIN RAISE EXCEPTION 'app must name a role other than the owner role and the session user'; END $$;
\endif
\if :superuser_session
\else
  DO $$ BEGIN RAISE EXCEPTION 'run this script as the bootstrap superuser'; END $$;
\endif
\if :owner_usable
\else
  DO $$ BEGIN RAISE EXCEPTION 'the owner role is missing or a superuser: run db-owner-migration.sql first'; END $$;
\endif

\if :role_exists
  SELECT rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls
           OR NOT rolcanlogin AS role_attributes_wrong,
         concat_ws(',',
           CASE WHEN rolsuper THEN 'SUPERUSER' END, CASE WHEN rolcreatedb THEN 'CREATEDB' END,
           CASE WHEN rolcreaterole THEN 'CREATEROLE' END,
           CASE WHEN rolreplication THEN 'REPLICATION' END,
           CASE WHEN rolbypassrls THEN 'BYPASSRLS' END,
           CASE WHEN NOT rolcanlogin THEN 'NOLOGIN' END) AS role_attributes,
         (SELECT rolpassword IS NULL FROM pg_authid WHERE rolname = :'app') AS role_without_password
    FROM pg_roles WHERE rolname = :'app' \gset
\else
  \set role_attributes_wrong true
  \set role_attributes missing
  \set role_without_password true
\endif

\if :apply
  SET SESSION CHARACTERISTICS AS TRANSACTION READ WRITE;
  SET lock_timeout = '10s';
  BEGIN;
  \if :role_exists
  \else
    SELECT format('CREATE ROLE %I', :'app') \gexec
  \endif
  \if :role_attributes_wrong
    SELECT format('ALTER ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS',
                  :'app') \gexec
    SELECT concat_ws('|', 'changed', 'role', :'app', :'role_attributes');
  \endif
\else
  \if :role_attributes_wrong
    SELECT concat_ws('|', 'pending', 'role', :'app', :'role_attributes');
  \endif
\endif

-- A missing role has no oid, so every privilege reads as missing and nothing as owned. aclexplode
-- refuses an empty array, which an object stores once every privilege on it was revoked.
WITH ids AS (
    SELECT (SELECT oid FROM pg_roles WHERE rolname = :'owner') AS owner_oid,
           (SELECT oid FROM pg_roles WHERE rolname = :'app') AS app_oid,
           (SELECT oid FROM pg_namespace WHERE nspname = 'public') AS public_oid
), wanted (objtype, privilege, ord) AS (
    VALUES ('database', 'CONNECT', 1), ('schema', 'USAGE', 1),
           ('table', 'SELECT', 1), ('table', 'INSERT', 2), ('table', 'UPDATE', 3),
           ('table', 'DELETE', 4), ('matview', 'SELECT', 1),
           ('sequence', 'USAGE', 1), ('sequence', 'SELECT', 2), ('sequence', 'UPDATE', 3),
           ('routine', 'EXECUTE', 1)
), objects (step, kind, identity, objtype, acl, grant_target) AS (
    SELECT 1, 'database', quote_ident(d.datname), 'database',
           coalesce(d.datacl, acldefault('d', d.datdba)), format('ON DATABASE %I', d.datname)
      FROM pg_database d
     WHERE d.datname = current_database()
    UNION ALL
    SELECT 2, 'schema', 'public', 'schema', coalesce(n.nspacl, acldefault('n', n.nspowner)),
           'ON SCHEMA public'
      FROM pg_namespace n, ids
     WHERE n.oid = ids.public_oid
    UNION ALL
    SELECT CASE c.relkind WHEN 'S' THEN 4 ELSE 3 END,
           CASE c.relkind WHEN 'r' THEN 'table' WHEN 'p' THEN 'partitioned table'
                          WHEN 'v' THEN 'view' WHEN 'm' THEN 'materialized view'
                          WHEN 'f' THEN 'foreign table' ELSE 'sequence' END,
           format('public.%I', c.relname),
           CASE c.relkind WHEN 'S' THEN 'sequence' WHEN 'm' THEN 'matview' ELSE 'table' END,
           coalesce(c.relacl,
                    acldefault(CASE c.relkind WHEN 'S' THEN 's' ELSE 'r' END::"char", c.relowner)),
           format('ON %s public.%I', CASE c.relkind WHEN 'S' THEN 'SEQUENCE' ELSE 'TABLE' END, c.relname)
      FROM pg_class c, ids
     WHERE c.relnamespace = ids.public_oid AND c.relowner = ids.owner_oid
       AND c.relkind IN ('r', 'p', 'v', 'm', 'f', 'S')
    UNION ALL
    SELECT 5, CASE p.prokind WHEN 'p' THEN 'procedure' ELSE 'function' END,
           p.oid::regprocedure::text, 'routine', coalesce(p.proacl, acldefault('f', p.proowner)),
           format('ON ROUTINE %s', p.oid::regprocedure)
      FROM pg_proc p, ids
     WHERE p.pronamespace = ids.public_oid AND p.proowner = ids.owner_oid AND p.prokind IN ('f', 'p')
), defaults (step, kind, identity, objtype, acl, grant_target) AS (
    SELECT 6, 'default privileges', t.label, t.objtype, d.defaclacl, 'ON ' || t.keyword
      FROM (VALUES ('r', 'tables', 'table', 'TABLES'), ('S', 'sequences', 'sequence', 'SEQUENCES'),
                   ('f', 'routines', 'routine', 'ROUTINES')) AS t (code, label, objtype, keyword)
      CROSS JOIN ids
      LEFT JOIN pg_default_acl d
        ON d.defaclrole = ids.owner_oid AND d.defaclnamespace = ids.public_oid
       AND d.defaclobjtype = t.code::"char"
), missing AS (
    SELECT o.step, o.kind, o.identity,
           string_agg(w.privilege, ', ' ORDER BY w.ord) AS privileges,
           CASE WHEN o.step = 6
                THEN format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT %s %s TO %I',
                            :'owner', string_agg(w.privilege, ', ' ORDER BY w.ord), o.grant_target, :'app')
                ELSE format('GRANT %s %s TO %I',
                            string_agg(w.privilege, ', ' ORDER BY w.ord), o.grant_target, :'app')
           END AS ddl
      FROM (SELECT * FROM objects UNION ALL SELECT * FROM defaults) o
      JOIN wanted w ON w.objtype = o.objtype
     WHERE NOT EXISTS (SELECT FROM aclexplode(nullif(o.acl, '{}'::aclitem[])) a
                        WHERE a.grantee = (SELECT app_oid FROM ids) AND a.privilege_type = w.privilege)
     GROUP BY o.step, o.kind, o.identity, o.grant_target
), memberships AS (
    SELECT 7 AS step, 'membership' AS kind, quote_ident(:'owner') AS identity,
           'granted by ' || pg_get_userbyid(m.grantor) AS privileges,
           format('REVOKE %I FROM %I GRANTED BY %I', :'owner', :'app', pg_get_userbyid(m.grantor)) AS ddl
      FROM pg_auth_members m, ids
     WHERE m.roleid = ids.owner_oid AND m.member = ids.app_oid
), owned (step, kind, identity) AS (
    SELECT 8, 'owned database', quote_ident(d.datname)
      FROM pg_database d, ids WHERE d.datname = current_database() AND d.datdba = ids.app_oid
    UNION ALL
    SELECT 8, 'owned schema', quote_ident(n.nspname)
      FROM pg_namespace n, ids WHERE n.nspowner = ids.app_oid
    UNION ALL
    SELECT 8, 'owned relation', format('%I.%I', n.nspname, c.relname)
      FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace, ids
     WHERE c.relowner = ids.app_oid AND c.relkind IN ('r', 'p', 'v', 'm', 'f', 'S')
    UNION ALL
    SELECT 8, 'owned routine', p.oid::regprocedure::text
      FROM pg_proc p, ids WHERE p.proowner = ids.app_oid
    UNION ALL
    SELECT 8, 'owned type', format('%I.%I', n.nspname, t.typname)
      FROM pg_type t JOIN pg_namespace n ON n.oid = t.typnamespace, ids
     WHERE t.typowner = ids.app_oid AND t.typtype IN ('d', 'e', 'r')
    UNION ALL
    SELECT 9, 'indirect membership', quote_ident(:'owner')
      FROM ids
     WHERE coalesce(pg_has_role(ids.app_oid, ids.owner_oid, 'MEMBER'), false)
       AND NOT EXISTS (SELECT FROM pg_auth_members m
                        WHERE m.roleid = ids.owner_oid AND m.member = ids.app_oid)
), outstanding AS (
    SELECT step, kind, identity, privileges AS detail, ddl, true AS fixable FROM missing
    UNION ALL
    SELECT step, kind, identity, privileges, ddl, true FROM memberships
    UNION ALL
    SELECT step, kind, identity, quote_ident(:'app'), NULL, false FROM owned
)
SELECT line, ddl
  FROM (SELECT step, kind, identity,
               format('SELECT %L', concat_ws('|',
                   CASE WHEN NOT fixable THEN 'foreign'
                        WHEN :'apply'::boolean THEN 'changed' ELSE 'pending' END,
                   kind, identity, detail)) AS line,
               CASE WHEN fixable AND :'apply'::boolean THEN ddl END AS ddl
          FROM outstanding
        UNION ALL
        SELECT 99, '', '',
               format('SELECT %L', format('summary|%s=%s|foreign=%s',
                   CASE WHEN :'apply'::boolean THEN 'changed' ELSE 'pending' END,
                   count(*) FILTER (WHERE fixable), count(*) FILTER (WHERE NOT fixable))),
               NULL
          FROM outstanding) report
 ORDER BY step, kind, identity
\gexec

\if :apply
  COMMIT;
\endif
\if :role_without_password
  SELECT concat_ws('|', 'password', 'role', :'app', 'unset: run \password ' || :'app');
\endif
