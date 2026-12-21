-- The public variant's entry points list its pages below the public route; the next snapshot
-- build stores the public variant anew with those paths (REQ-CATX-016).
DELETE FROM exchange_catalog_page
WHERE version_id IN (SELECT id FROM exchange_catalog_version WHERE variant = 'PUBLIC');

DELETE FROM exchange_catalog_version
WHERE variant = 'PUBLIC';
