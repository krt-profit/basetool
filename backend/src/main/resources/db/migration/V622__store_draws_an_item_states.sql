-- An item whose draws the catalogue states has a row as well, which an unreadable draw keeps
-- (REQ-P4K-003, REQ-P4K-119).
ALTER TABLE game_item_unstated_draw
    DROP CONSTRAINT ck_game_item_unstated_draw_any;