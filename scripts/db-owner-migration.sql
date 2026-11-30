-- Hands a service database from the bootstrap superuser to its owner role (REQ-DATA-050).
-- As the superuser: psql -v owner=<role> [-v mode=apply] -f -  (mode=report is read-only).
-- Prints status|kind|object|current owner per object (pending, changed or foreign), then a summary.
-- Extension members stay with the extension's owner; another role's objects are never moved.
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
  \warn 'usage: psql -v owner=<role> [-v mode=report|apply] -f db-owner-migration.sql'
  DO $$ BEGIN RAISE EXCEPTION 'the psql variable owner is not set'; END $$;
\endif
\if :{?mode}
\else
  \set mode report
\endif

SELECT :'mode' IN ('report', 'apply') AS mode_known,
       :'mode' = 'apply' AS apply,
       :'owner' <> '' AND :'owner' <> current_user AS owner_usable,
       EXISTS (SELECT FROM pg_roles WHERE rolname = current_user AND rolsuper) AS superuser_session,
       EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner') AS role_exists \gset

\if :mode_known
\else
  DO $$ BEGIN RAISE EXCEPTION 'mode must be report or apply'; END $$;
\endif
\if :owner_usable
\else
  DO $$ BEGIN RAISE EXCEPTION 'owner must name a role other than the session user'; END $$;
\endif
\if :superuser_session
\else
  DO $$ BEGIN RAISE EXCEPTION 'run this script as the bootstrap superuser'; END $$;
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
         (SELECT rolpassword IS NULL FROM pg_authid WHERE rolname = :'owner') AS role_without_password
    FROM pg_roles WHERE rolname = :'owner' \gset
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
    SELECT format('CREATE ROLE %I', :'owner') \gexec
  \endif
  \if :role_attributes_wrong
    SELECT format('ALTER ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS',
                  :'owner') \gexec
    SELECT concat_ws('|', 'changed', 'role', :'owner', :'role_attributes');
  \endif
\else
  \if :role_attributes_wrong
    SELECT concat_ws('|', 'pending', 'role', :'owner', :'role_attributes');
  \endif
\endif

-- Linked sequences (serial, identity) carry no statement: they move with their table.
WITH owner_role AS (
    SELECT oid FROM pg_roles WHERE rolname = :'owner'
), transferable AS (
    SELECT oid FROM pg_roles WHERE rolsuper OR rolname = 'pg_database_owner'
), extension_member AS (
    SELECT classid, objid FROM pg_depend WHERE deptype = 'e'
), schemas AS (
    SELECT n.oid, n.nspname, n.nspowner
      FROM pg_namespace n
     WHERE n.nspname NOT IN ('pg_catalog', 'information_schema', 'pg_toast')
       AND n.nspname !~ '^pg_(toast_)?temp_'
       AND NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_namespace'::regclass AND e.objid = n.oid)
), inventory (step, kind, identity, owner_oid, ddl) AS (
    SELECT 1, 'database', quote_ident(d.datname), d.datdba,
           format('ALTER DATABASE %I OWNER TO %I', d.datname, :'owner')
      FROM pg_database d
     WHERE d.datname = current_database()
    UNION ALL
    SELECT 2, 'schema', quote_ident(s.nspname), s.nspowner,
           format('ALTER SCHEMA %I OWNER TO %I', s.nspname, :'owner')
      FROM schemas s
    UNION ALL
    SELECT CASE c.relkind WHEN 'S' THEN 4 ELSE 3 END,
           CASE c.relkind WHEN 'r' THEN 'table' WHEN 'p' THEN 'partitioned table'
                          WHEN 'v' THEN 'view' WHEN 'm' THEN 'materialized view'
                          WHEN 'f' THEN 'foreign table' WHEN 'S' THEN 'sequence'
                          ELSE 'type' END,
           format('%I.%I', s.nspname, c.relname), c.relowner,
           CASE WHEN c.relkind = 'S' AND EXISTS (
                       SELECT FROM pg_depend d
                        WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid
                          AND d.refclassid = 'pg_class'::regclass AND d.deptype IN ('a', 'i'))
                THEN NULL
                ELSE format('ALTER %s %I.%I OWNER TO %I',
                            CASE c.relkind WHEN 'v' THEN 'VIEW' WHEN 'm' THEN 'MATERIALIZED VIEW'
                                           WHEN 'f' THEN 'FOREIGN TABLE' WHEN 'S' THEN 'SEQUENCE'
                                           WHEN 'c' THEN 'TYPE' ELSE 'TABLE' END,
                            s.nspname, c.relname, :'owner')
           END
      FROM pg_class c
      JOIN schemas s ON s.oid = c.relnamespace
     WHERE c.relkind IN ('r', 'p', 'v', 'm', 'f', 'S', 'c')
       AND NOT EXISTS (SELECT FROM extension_member e
                        WHERE (e.classid = 'pg_class'::regclass AND e.objid = c.oid)
                           OR (e.classid = 'pg_type'::regclass AND e.objid = c.reltype))
    UNION ALL
    SELECT 5, CASE p.prokind WHEN 'p' THEN 'procedure' WHEN 'a' THEN 'aggregate' ELSE 'function' END,
           p.oid::regprocedure::text, p.proowner,
           format('ALTER ROUTINE %s OWNER TO %I', p.oid::regprocedure, :'owner')
      FROM pg_proc p
      JOIN schemas s ON s.oid = p.pronamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_proc'::regclass AND e.objid = p.oid)
    UNION ALL
    SELECT 6, CASE t.typtype WHEN 'd' THEN 'domain' ELSE 'type' END,
           format('%I.%I', s.nspname, t.typname), t.typowner,
           format('ALTER %s %I.%I OWNER TO %I', CASE t.typtype WHEN 'd' THEN 'DOMAIN' ELSE 'TYPE' END,
                  s.nspname, t.typname, :'owner')
      FROM pg_type t
      JOIN schemas s ON s.oid = t.typnamespace
     WHERE t.typtype IN ('d', 'e', 'r')
       AND NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_type'::regclass AND e.objid = t.oid)
    UNION ALL
    SELECT 7, 'statistics', format('%I.%I', s.nspname, x.stxname), x.stxowner,
           format('ALTER STATISTICS %I.%I OWNER TO %I', s.nspname, x.stxname, :'owner')
      FROM pg_statistic_ext x
      JOIN schemas s ON s.oid = x.stxnamespace
    UNION ALL
    SELECT 7, 'collation', format('%I.%I', s.nspname, o.collname), o.collowner,
           format('ALTER COLLATION %I.%I OWNER TO %I', s.nspname, o.collname, :'owner')
      FROM pg_collation o
      JOIN schemas s ON s.oid = o.collnamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_collation'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 7, 'conversion', format('%I.%I', s.nspname, v.conname), v.conowner,
           format('ALTER CONVERSION %I.%I OWNER TO %I', s.nspname, v.conname, :'owner')
      FROM pg_conversion v
      JOIN schemas s ON s.oid = v.connamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_conversion'::regclass AND e.objid = v.oid)
    UNION ALL
    SELECT 7, 'operator', o.oid::regoperator::text, o.oprowner,
           format('ALTER OPERATOR %s OWNER TO %I', o.oid::regoperator, :'owner')
      FROM pg_operator o
      JOIN schemas s ON s.oid = o.oprnamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_operator'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 7, 'operator class', format('%I.%I using %I', s.nspname, o.opcname, a.amname), o.opcowner,
           format('ALTER OPERATOR CLASS %I.%I USING %I OWNER TO %I',
                  s.nspname, o.opcname, a.amname, :'owner')
      FROM pg_opclass o
      JOIN schemas s ON s.oid = o.opcnamespace
      JOIN pg_am a ON a.oid = o.opcmethod
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_opclass'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 7, 'operator family', format('%I.%I using %I', s.nspname, o.opfname, a.amname), o.opfowner,
           format('ALTER OPERATOR FAMILY %I.%I USING %I OWNER TO %I',
                  s.nspname, o.opfname, a.amname, :'owner')
      FROM pg_opfamily o
      JOIN schemas s ON s.oid = o.opfnamespace
      JOIN pg_am a ON a.oid = o.opfmethod
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_opfamily'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 7, 'text search configuration', format('%I.%I', s.nspname, o.cfgname), o.cfgowner,
           format('ALTER TEXT SEARCH CONFIGURATION %I.%I OWNER TO %I', s.nspname, o.cfgname, :'owner')
      FROM pg_ts_config o
      JOIN schemas s ON s.oid = o.cfgnamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_ts_config'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 7, 'text search dictionary', format('%I.%I', s.nspname, o.dictname), o.dictowner,
           format('ALTER TEXT SEARCH DICTIONARY %I.%I OWNER TO %I', s.nspname, o.dictname, :'owner')
      FROM pg_ts_dict o
      JOIN schemas s ON s.oid = o.dictnamespace
     WHERE NOT EXISTS (SELECT FROM extension_member e
                        WHERE e.classid = 'pg_ts_dict'::regclass AND e.objid = o.oid)
    UNION ALL
    SELECT 8, 'large object', l.oid::text, l.lomowner,
           format('ALTER LARGE OBJECT %s OWNER TO %I', l.oid, :'owner')
      FROM pg_largeobject_metadata l
), outstanding AS (
    SELECT i.step, i.kind, i.identity, i.ddl,
           pg_get_userbyid(i.owner_oid) AS current_owner,
           i.owner_oid IN (SELECT oid FROM transferable) AS movable
      FROM inventory i
     WHERE i.owner_oid IS DISTINCT FROM (SELECT oid FROM owner_role)
)
SELECT line, ddl
  FROM (SELECT step, kind, identity,
               format('SELECT %L', concat_ws('|',
                   CASE WHEN NOT movable THEN 'foreign'
                        WHEN :'apply'::boolean THEN 'changed' ELSE 'pending' END,
                   kind, identity, current_owner)) AS line,
               CASE WHEN movable AND :'apply'::boolean THEN ddl END AS ddl
          FROM outstanding
        UNION ALL
        SELECT 99, '', '',
               format('SELECT %L', format('summary|%s=%s|foreign=%s',
                   CASE WHEN :'apply'::boolean THEN 'changed' ELSE 'pending' END,
                   count(*) FILTER (WHERE movable), count(*) FILTER (WHERE NOT movable))),
               NULL
          FROM outstanding) report
 ORDER BY step, kind, identity
\gexec

\if :apply
  COMMIT;
\endif
\if :role_without_password
  SELECT concat_ws('|', 'password', 'role', :'owner', 'unset: run \password ' || :'owner');
\endif
