/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeDrive;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The external references of trade catalogue rows as the database holds them (REQ-TXCH-004). */
@SpringBootTest
@Transactional
class CatalogueTradeReferenceReaderIntegrationTest {

  private static final int UEX_ID = 987_001;

  @Autowired private CatalogueTradeReferenceReader reader;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void aTerminalStandsAtTheStationCityOrOutpostUexNames() {
    String system = "Trade system " + UUID.randomUUID();
    String station = "Trade station " + UUID.randomUUID();
    String city = "Trade city " + UUID.randomUUID();
    jdbc.update(
        "INSERT INTO space_station (id, version, name, id_space_station, star_system_name)"
            + " VALUES (?, 0, ?, 987101, ?)",
        UUID.randomUUID(),
        station,
        system);
    jdbc.update(
        "INSERT INTO city (id, version, name, id_city, star_system_name)"
            + " VALUES (?, 0, ?, 987102, ?)",
        UUID.randomUUID(),
        city,
        system);
    UUID atStation = terminal("At station", UEX_ID, "space_station_name", station, system);
    UUID inCity = terminal("In city", UEX_ID + 1, "city_name", city, system);
    UUID atOutpost = terminal("At outpost", UEX_ID + 2, "outpost_name", "HDMS-Trade", system);
    UUID alone = terminal("Alone", null, "outpost_name", null, system);

    var terminals = reader.terminals(Set.of(atStation, inCity, atOutpost, alone));

    assertThat(terminals.get(atStation).place())
        .isEqualTo(new CatalogueTradePlace(station, null, 987101));
    assertThat(terminals.get(inCity).place())
        .isEqualTo(new CatalogueTradePlace(city, 987102, null));
    assertThat(terminals.get(atOutpost).place())
        .isEqualTo(new CatalogueTradePlace("HDMS-Trade", null, null));
    assertThat(terminals.get(alone).place())
        .isEqualTo(new CatalogueTradePlace("Alone", null, null));
    assertThat(terminals.get(atStation).uexId()).isEqualTo(UEX_ID);
    assertThat(terminals.get(alone).uexId()).isNull();
  }

  @Test
  void aStarmapObjectIsNamedByItsStationBeforeItsTerminal() {
    UUID object = TestPlaces.visibleNode(jdbc);
    UUID bare = TestPlaces.visibleNode(jdbc);
    jdbc.update(
        "INSERT INTO terminal (id, name, starmap_object_id) VALUES (?, 'Trade kiosk', ?)",
        UUID.randomUUID(),
        object);
    jdbc.update(
        "INSERT INTO space_station (id, version, name, id_space_station, starmap_object_id)"
            + " VALUES (?, 0, 'Trade port', 987103, ?)",
        UUID.randomUUID(),
        object);

    assertThat(reader.placesAt(Set.of(object, bare)))
        .containsExactly(Map.entry(object, new CatalogueTradePlace("Trade port", null, 987103)));
  }

  @Test
  void aHiddenStarmapObjectGivesNoGuid() {
    UUID shown = TestPlaces.visibleNode(jdbc);
    UUID hidden = TestPlaces.visibleNode(jdbc);
    jdbc.update("UPDATE starmap_object SET p4k_hidden_at = now() WHERE id = ?", hidden);

    assertThat(reader.starmapGuids(Set.of(shown, hidden)))
        .containsExactly(Map.entry(shown, TestPlaces.guidOf(jdbc, shown)));
  }

  @Test
  void aGatewayIsNamedByTheJumpPointStationInItsOrbit() {
    String system = "Trade system " + UUID.randomUUID();
    UUID withStation = orbit("Trade gateway A", system);
    UUID without = orbit("Trade gateway B", system);
    station("Trade depot", 987104, "Trade gateway A", system, false);
    station("Trade gateway station", 987105, "Trade gateway A", system, true);

    var gateways = reader.gateways(Set.of(withStation, without));

    assertThat(gateways.get(withStation).place())
        .isEqualTo(new CatalogueTradePlace("Trade gateway station", null, 987105));
    assertThat(gateways.get(without).place())
        .isEqualTo(new CatalogueTradePlace("Trade gateway B", null, null));
  }

  @Test
  void aQuantumDriveCarriesSizeClassAndGrade() {
    UUID drive = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO game_item (id, name, kind, source_systems, wiki_type, size_class, grade,"
            + " item_class, uex_item_id)"
            + " VALUES (?, 'Trade drive', 'GENERIC', 'UEX_ONLY', 'QuantumDrive', 2, 'A',"
            + " 'CIVILIAN', ?)",
        drive,
        UEX_ID);

    assertThat(reader.drives(Set.of(drive)))
        .containsExactly(
            Map.entry(
                drive,
                new CatalogueTradeDrive(
                    UEX_ID, "Trade drive", 2, ShipComponentClass.CIVILIAN, "A")));
    assertThat(reader.idsByUexId(CatalogueTradeKind.QUANTUM_DRIVE, Set.of(UEX_ID)))
        .containsExactly(Map.entry(UEX_ID, drive));
  }

  @Test
  void eachKindWithAUexIdIsFoundByIt() {
    UUID terminal = terminal("By UEX id", UEX_ID, "outpost_name", null, null);
    UUID system = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO star_system (id, version, name, id_system) VALUES (?, 0, ?, ?)",
        system,
        "Trade system " + system,
        UEX_ID);
    UUID commodity = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type, id_commodity,"
            + " is_manual_raw_material, is_job_order, is_visible, source_systems)"
            + " VALUES (?, ?, 'REFINED', 'SCU', ?, false, false, true, 'UEX_ONLY')",
        commodity,
        "Trade commodity " + commodity,
        UEX_ID);
    UUID ship = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, uex_vehicle_id) VALUES (?, ?, ?)",
        ship,
        "Trade hull " + ship,
        UEX_ID);
    Map<CatalogueTradeKind, UUID> rows =
        Map.of(
            CatalogueTradeKind.TERMINAL, terminal,
            CatalogueTradeKind.STAR_SYSTEM, system,
            CatalogueTradeKind.COMMODITY, commodity,
            CatalogueTradeKind.SHIP_TYPE, ship);

    rows.forEach((kind, id) ->
        assertThat(reader.idsByUexId(kind, Set.of(UEX_ID, UEX_ID + 9)))
            .as(kind.name())
            .containsExactly(Map.entry(UEX_ID, id)));
    assertThat(reader.names(CatalogueTradeKind.SHIP_TYPE, Set.of(ship)).get(ship).name())
        .isEqualTo("Trade hull " + ship);
  }

  @Test
  void aCategoryHasNoUexId() {
    assertThat(reader.idsByUexId(CatalogueTradeKind.CATEGORY, Set.of(1))).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(CatalogueTradeKind.class)
  void anUnknownRowIsAbsentInEveryKind(CatalogueTradeKind kind) {
    assertThat(reader.names(kind, Set.of(UUID.randomUUID()))).isEmpty();
    assertThat(reader.names(kind, Set.of())).isEmpty();
  }

  private UUID terminal(String name, Integer uexId, String column, String place, String system) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, id_terminal, star_system_name, "
            + column
            + ")"
            + " VALUES (?, ?, ?, ?, ?)",
        id,
        name,
        uexId,
        system,
        place);
    return id;
  }

  private UUID orbit(String name, String system) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO orbit (id, version, name, star_system_name) VALUES (?, 0, ?, ?)",
        id,
        name,
        system);
    return id;
  }

  private void station(String name, int uexId, String orbit, String system, boolean jumpPoint) {
    jdbc.update(
        "INSERT INTO space_station (id, version, name, id_space_station, orbit_name,"
            + " star_system_name, is_jump_point) VALUES (?, 0, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        name,
        uexId,
        orbit,
        system,
        jumpPoint);
  }
}
