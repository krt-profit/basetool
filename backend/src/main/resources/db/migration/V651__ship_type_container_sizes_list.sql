-- The comma-separated container sizes become a list (REQ-TRADE-018). A value with any entry that is
-- not a number is unknown, never half-parsed, as the UEX sync parses it.
ALTER TABLE ship_type
    ALTER COLUMN container_sizes TYPE INTEGER[] USING CASE
        WHEN container_sizes ~ '^\s*\d{1,9}\s*(,\s*\d{1,9}\s*)*$'
            THEN string_to_array(regexp_replace(container_sizes, '\s', '', 'g'), ',')::INTEGER[]
    END;
