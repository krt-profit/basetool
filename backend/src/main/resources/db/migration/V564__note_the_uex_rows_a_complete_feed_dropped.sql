-- REQ-P4K-036: whether the last complete UEX feed contained the row. A storage place leaves a city or
-- space station UEX dropped for its live successor; is_available_live keeps UEX's own last statement.
ALTER TABLE city
    ADD COLUMN uex_reported BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE space_station
    ADD COLUMN uex_reported BOOLEAN NOT NULL DEFAULT TRUE;
