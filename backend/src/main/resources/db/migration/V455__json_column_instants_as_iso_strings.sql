-- Decimal epoch seconds become the ISO-8601 UTC string java.time's ISO_INSTANT prints:
-- the fraction in groups of three digits, none for a whole second.
CREATE FUNCTION iso_instant_from_epoch_seconds(instant jsonb) RETURNS jsonb
    LANGUAGE sql IMMUTABLE STRICT
    RETURN CASE
        WHEN jsonb_typeof(instant) = 'number' THEN (
            SELECT to_jsonb(
                       to_char(to_timestamp(seconds) AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS')
                       || CASE
                              WHEN nanos = 0 THEN ''
                              WHEN nanos % 1000000 = 0 THEN '.' || lpad((nanos / 1000000)::text, 3, '0')
                              WHEN nanos % 1000 = 0 THEN '.' || lpad((nanos / 1000)::text, 6, '0')
                              ELSE '.' || lpad(nanos::text, 9, '0')
                          END
                       || 'Z')
              FROM (SELECT floor(instant::numeric) AS seconds,
                           ((instant::numeric - floor(instant::numeric)) * 1000000000)::bigint AS nanos)
                   AS parts)
        ELSE instant
    END;

CREATE FUNCTION iso_instants_at_key(elements jsonb, instant_key text) RETURNS jsonb
    LANGUAGE sql IMMUTABLE STRICT
    RETURN (
        SELECT COALESCE(
                   jsonb_agg(
                       CASE
                           WHEN jsonb_typeof(element -> instant_key) = 'number' THEN jsonb_set(
                               element, ARRAY[instant_key],
                               iso_instant_from_epoch_seconds(element -> instant_key))
                           ELSE element
                       END
                       ORDER BY ordinal),
                   '[]'::jsonb)
          FROM jsonb_array_elements(elements) WITH ORDINALITY AS listed(element, ordinal));

UPDATE game_item
   SET wiki_metadata = jsonb_set(wiki_metadata, '{sourceUpdatedAt}',
                                 iso_instant_from_epoch_seconds(wiki_metadata -> 'sourceUpdatedAt'))
 WHERE jsonb_typeof(wiki_metadata -> 'sourceUpdatedAt') = 'number';

UPDATE game_item
   SET wiki_metadata = jsonb_set(wiki_metadata, '{uexPriceEvidence}',
                                 iso_instants_at_key(wiki_metadata -> 'uexPriceEvidence', 'updatedAt'))
 WHERE jsonb_typeof(wiki_metadata -> 'uexPriceEvidence') = 'array'
   AND jsonb_path_exists(wiki_metadata, '$.uexPriceEvidence[*].updatedAt ? (@.type() == "number")');

UPDATE material_claim
   SET changes = iso_instants_at_key(changes, 'recordedAt')
 WHERE jsonb_path_exists(changes, '$[*].recordedAt ? (@.type() == "number")');

UPDATE material_provision_credit
   SET fact_history = iso_instants_at_key(fact_history, 'recordedAt')
 WHERE jsonb_path_exists(fact_history, '$[*].recordedAt ? (@.type() == "number")');

DROP FUNCTION iso_instants_at_key(jsonb, text);
DROP FUNCTION iso_instant_from_epoch_seconds(jsonb);
