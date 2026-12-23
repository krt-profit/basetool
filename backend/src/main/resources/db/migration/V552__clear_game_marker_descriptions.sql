UPDATE game_item
SET description_en = NULL,
    p4k_value_origins = p4k_value_origins - 'description_en'
WHERE btrim(description_en, E' \t\r\n') ~
    '^(\$%/[0-9.]+_N/A|PLACEHOLDER|PH|TBD|<[-=]+ ?[A-Z]+ ?[-=]+>|! \S+ TRANSLATION NOT FOUND FOR LOCID: .+ !)$';

UPDATE game_item
SET description_de = NULL,
    p4k_value_origins = p4k_value_origins - 'description_de'
WHERE btrim(description_de, E' \t\r\n') ~
    '^(\$%/[0-9.]+_N/A|PLACEHOLDER|PH|TBD|<[-=]+ ?[A-Z]+ ?[-=]+>|! \S+ TRANSLATION NOT FOUND FOR LOCID: .+ !)$';

UPDATE ship_type
SET description_en = NULL,
    p4k_value_origins = p4k_value_origins - 'description_en'
WHERE btrim(description_en, E' \t\r\n') ~
    '^(\$%/[0-9.]+_N/A|PLACEHOLDER|PH|TBD|<[-=]+ ?[A-Z]+ ?[-=]+>|! \S+ TRANSLATION NOT FOUND FOR LOCID: .+ !)$';

UPDATE ship_type
SET description_de = NULL,
    p4k_value_origins = p4k_value_origins - 'description_de'
WHERE btrim(description_de, E' \t\r\n') ~
    '^(\$%/[0-9.]+_N/A|PLACEHOLDER|PH|TBD|<[-=]+ ?[A-Z]+ ?[-=]+>|! \S+ TRANSLATION NOT FOUND FOR LOCID: .+ !)$';
