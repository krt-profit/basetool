-- REQ-P4K-079: recovers replaced output names no change report holds. A name key no active blueprint
-- carries, whose held rows that name an item all name one, becomes a former name of the blueprints
-- producing that item while they make one product. The name key mirrors BlueprintNameNormalizer.
WITH held AS (
    SELECT product_key, product_name, output_item_id FROM personal_blueprint
    UNION ALL
    SELECT product_key, product_name, output_item_id FROM default_blueprint
    UNION ALL
    SELECT product_key, product_name, output_item_id FROM blueprint_external_alias
),
     carried AS (
         SELECT DISTINCT lower(btrim(regexp_replace(
                 translate(n.name, '“”„‟‘’‚‛′`', '""""' || repeat('''', 6)), '\s+', ' ', 'g')))
                             AS name_key
         FROM (SELECT b.output_name AS name
               FROM blueprint b
               WHERE b.scwiki_deleted_at IS NULL
                 AND b.output_name IS NOT NULL
               UNION ALL
               SELECT f.name
               FROM blueprint_former_name f
                        JOIN blueprint b ON b.id = f.blueprint_id
               WHERE b.scwiki_deleted_at IS NULL) n
     ),
     stranded AS (
         SELECT h.product_key, (array_agg(DISTINCT h.output_item_id))[1] AS item
         FROM held h
         WHERE h.output_item_id IS NOT NULL
           AND h.product_key !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
           AND h.product_key NOT IN (SELECT name_key FROM carried)
         GROUP BY h.product_key
         HAVING count(DISTINCT h.output_item_id) = 1
     ),
     producing AS (
         SELECT s.product_key,
                b.id                                                       AS blueprint_id,
                COALESCE(b.produced_item_guid::text, lower(b.output_name)) AS product
         FROM stranded s
                  JOIN blueprint b ON b.output_item_id = s.item
         WHERE b.scwiki_deleted_at IS NULL
           AND b.output_name IS NOT NULL
     ),
     one_product AS (
         SELECT product_key
         FROM producing
         GROUP BY product_key
         HAVING count(DISTINCT product) = 1
     ),
     named AS (
         SELECT DISTINCT ON (h.product_key) h.product_key, btrim(h.product_name) AS name
         FROM held h
                  JOIN one_product o ON o.product_key = h.product_key
         WHERE lower(btrim(regexp_replace(
                 translate(h.product_name, '“”„‟‘’‚‛′`', '""""' || repeat('''', 6)), '\s+', ' ',
                 'g'))) = h.product_key
         ORDER BY h.product_key, h.product_name
     )
INSERT INTO blueprint_former_name (blueprint_id, name)
SELECT p.blueprint_id, n.name
FROM producing p
         JOIN named n ON n.product_key = p.product_key
ON CONFLICT DO NOTHING;
