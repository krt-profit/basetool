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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexSpaceStationDto;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The UEX sync neither creates nor renames a storage place (REQ-P4K-036, REQ-P4K-037, REQ-P4K-115).
 */
@LeafServiceMockTest
class UexSyncStoragePlacesTest {

  /** A UEX id no other test uses. */
  private static final int UEX_ID = 1400050001;

  /** The UEX id of the row that follows the one of {@link #UEX_ID}. */
  private static final int NEXT_UEX_ID = UEX_ID + 1;

  private static final OffsetDateTime LONG_AGO = OffsetDateTime.parse("2001-01-01T00:00:00Z");

  private static final String MISSING_SINCE_LONG_AGO =
      "SELECT count(*) FROM %s WHERE %s = ? AND storage_place_missing_since = ?";

  @Autowired private UexClient uexClient;
  @Autowired private UexUniverseSyncService service;
  @Autowired private LocationService locationService;
  @Autowired private UexStoragePlaceRows placeRows;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the rows the sync committed in its own transactions. */
  @AfterEach
  void cleanUp() {
    jdbc.queryForList(
            "SELECT l.id FROM location l LEFT JOIN city c ON c.id = l.city_id"
                + " LEFT JOIN space_station s ON s.id = l.space_station_id"
                + " WHERE c.id_city IN (?, ?) OR s.id_space_station IN (?, ?)",
            UUID.class,
            UEX_ID,
            NEXT_UEX_ID,
            UEX_ID,
            NEXT_UEX_ID)
        .forEach(place -> {
          jdbc.update("UPDATE location SET city_id = NULL WHERE id = ?", place);
          jdbc.update(
              "UPDATE city SET starmap_object_id = NULL WHERE starmap_object_id = ?", place);
          jdbc.update(
              "UPDATE space_station SET starmap_object_id = NULL WHERE starmap_object_id = ?",
              place);
          TestPlaces.deleteLocation(jdbc, place);
        });
    jdbc.update("DELETE FROM city WHERE id_city IN (?, ?)", UEX_ID, NEXT_UEX_ID);
    jdbc.update("DELETE FROM space_station WHERE id_space_station IN (?, ?)", UEX_ID, NEXT_UEX_ID);
  }

  @Test
  void aNewLiveCityAndStation_getNoStoragePlace() {
    String name = "Krt Sync " + UUID.randomUUID();
    when(uexClient.getCities()).thenReturn(new UexClient.FetchResult<>(List.of(city(name)), true));
    when(uexClient.getSpaceStations())
        .thenReturn(new UexClient.FetchResult<>(List.of(station(name)), true));
    int before = locations();

    service.syncCities();
    service.syncSpaceStations();

    assertThat(count("SELECT count(*) FROM city WHERE id_city = ?", UEX_ID)).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM space_station WHERE id_space_station = ?", UEX_ID))
        .isEqualTo(1);
    assertThat(locations()).isEqualTo(before);
  }

  @Test
  void aRenamedCity_leavesTheCuratedNameOfItsPlace_whichCarriesBothNames() {
    String uexName = "Krt Sync " + UUID.randomUUID();
    String curated = "Krt Depot " + UUID.randomUUID();
    UUID cityId = UUID.randomUUID();
    UUID placeId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO city (id, version, created_at, updated_at, name, id_city, is_available_live)"
            + " VALUES (?, 0, now(), now(), ?, ?, true)",
        cityId,
        "Krt Old " + cityId,
        UEX_ID);
    TestPlaces.insertLocation(jdbc, placeId, curated);
    jdbc.update("UPDATE location SET city_id = ? WHERE id = ?", cityId, placeId);
    when(uexClient.getCities())
        .thenReturn(new UexClient.FetchResult<>(List.of(city(uexName)), true));

    service.syncCities();

    assertThat(locationService.getLocation(placeId))
        .satisfies(place -> {
          assertThat(place.name()).isEqualTo(curated);
          assertThat(place.uexName()).isEqualTo(uexName);
        });
  }

  @Test
  void aCityAndAStationThatGoLive_missTheirStoragePlaceFromThenOn_whileALiveOneKeepsItsTime() {
    String name = "Krt Sync " + UUID.randomUUID();
    jdbc.update(
        "INSERT INTO city (id, version, name, id_city, is_available_live,"
            + " storage_place_missing_since) VALUES (?, 0, ?, ?, false, ?)",
        UUID.randomUUID(),
        name,
        UEX_ID,
        LONG_AGO);
    jdbc.update(
        "INSERT INTO space_station (id, version, name, id_space_station, is_available_live,"
            + " storage_place_missing_since) VALUES (?, 0, ?, ?, false, ?)",
        UUID.randomUUID(),
        name,
        UEX_ID,
        LONG_AGO);
    when(uexClient.getCities()).thenReturn(new UexClient.FetchResult<>(List.of(city(name)), true));
    when(uexClient.getSpaceStations())
        .thenReturn(new UexClient.FetchResult<>(List.of(station(name)), true));

    service.syncCities();
    service.syncSpaceStations();

    assertThat(count(MISSING_SINCE_LONG_AGO.formatted("city", "id_city"), UEX_ID, LONG_AGO))
        .isZero();
    assertThat(
            count(
                MISSING_SINCE_LONG_AGO.formatted("space_station", "id_space_station"),
                UEX_ID,
                LONG_AGO))
        .isZero();

    jdbc.update(
        "UPDATE city SET storage_place_missing_since = ? WHERE id_city = ?", LONG_AGO, UEX_ID);
    service.syncCities();

    assertThat(count(MISSING_SINCE_LONG_AGO.formatted("city", "id_city"), UEX_ID, LONG_AGO))
        .isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(names = {"CITY", "SPACE_STATION"})
  void aRowMissingFromACompleteFeed_leavesThePlaceToItsSuccessor_andStaysLive(
      StarmapPlaceKind kind) {
    UUID placeId = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, placeId, "Krt Depot " + placeId);
    UUID gone = liveRow(kind, UEX_ID, placeId);
    UUID next = liveRow(kind, NEXT_UEX_ID, placeId);
    jdbc.update(
        "UPDATE location SET %s_id = ? WHERE id = ?".formatted(kind.getTable()), gone, placeId);

    syncOnlyTheSuccessor(kind, false);
    assertThat(rowOf(placeId, kind)).isEqualTo(gone);

    syncOnlyTheSuccessor(kind, true);
    assertThat(rowOf(placeId, kind)).isEqualTo(next);
    assertThat(
            jdbc.queryForObject(
                "SELECT is_available_live FROM %s WHERE id = ?".formatted(kind.getTable()),
                Boolean.class,
                gone))
        .isTrue();
  }

  @Test
  void aFeedWithARowWithoutAnId_decidesNothing() {
    UUID placeId = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, placeId, "Krt Depot " + placeId);
    UUID gone = liveRow(StarmapPlaceKind.CITY, UEX_ID, placeId);
    liveRow(StarmapPlaceKind.CITY, NEXT_UEX_ID, placeId);
    jdbc.update("UPDATE location SET city_id = ? WHERE id = ?", gone, placeId);
    when(uexClient.getCities())
        .thenReturn(
            new UexClient.FetchResult<>(
                List.of(
                    city(NEXT_UEX_ID, "Krt Next"), UexCityDto.builder().name("Krt No Id").build()),
                true));

    service.syncCities();
    placeRows.completeReferences();

    assertThat(rowOf(placeId, StarmapPlaceKind.CITY)).isEqualTo(gone);
  }

  /**
   * Syncs a feed that holds the successor alone and lets the storage places complete their rows.
   *
   * @param kind the table
   * @param complete whether the feed is complete
   */
  private void syncOnlyTheSuccessor(StarmapPlaceKind kind, boolean complete) {
    if (kind == StarmapPlaceKind.CITY) {
      when(uexClient.getCities())
          .thenReturn(
              new UexClient.FetchResult<>(List.of(city(NEXT_UEX_ID, "Krt Next")), complete));
      service.syncCities();
    } else {
      when(uexClient.getSpaceStations())
          .thenReturn(
              new UexClient.FetchResult<>(List.of(station(NEXT_UEX_ID, "Krt Next")), complete));
      service.syncSpaceStations();
    }
    placeRows.completeReferences();
  }

  /**
   * Stores a live row linked to a starmap object.
   *
   * @param kind the table
   * @param uexId the UEX id
   * @param objectId the object
   * @return the row's id
   */
  private UUID liveRow(StarmapPlaceKind kind, int uexId, UUID objectId) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO %s (id, version, name, %s, is_available_live, starmap_object_id)"
                .formatted(kind.getTable(), kind.getUexIdColumn())
            + " VALUES (?, 0, ?, ?, true, ?)",
        id,
        "Krt Row " + id,
        uexId,
        objectId);
    return id;
  }

  private UUID rowOf(UUID placeId, StarmapPlaceKind kind) {
    return jdbc.queryForObject(
        "SELECT %s_id FROM location WHERE id = ?".formatted(kind.getTable()), UUID.class, placeId);
  }

  private static UexCityDto city(String name) {
    return city(UEX_ID, name);
  }

  private static UexCityDto city(int uexId, String name) {
    return UexCityDto.builder().id(uexId).name(name).isAvailableLive(1).build();
  }

  private static UexSpaceStationDto station(String name) {
    return station(UEX_ID, name);
  }

  private static UexSpaceStationDto station(int uexId, String name) {
    return UexSpaceStationDto.builder().id(uexId).name(name).isAvailableLive(1).build();
  }

  private int locations() {
    return count("SELECT count(*) FROM location");
  }

  private int count(String sql, Object... args) {
    Integer rows = jdbc.queryForObject(sql, Integer.class, args);
    return rows == null ? 0 : rows;
  }
}
