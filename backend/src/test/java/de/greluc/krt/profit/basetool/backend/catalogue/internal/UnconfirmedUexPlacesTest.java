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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStarmapFixtures.seen;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The live UEX cities and space stations without a storage place (REQ-P4K-086): one without a
 * starmap object waits, one whose object is proposed counts as proposed, and one that is not live,
 * has a place or whose proposal was dismissed is neither.
 */
@SpringBootTest
@Transactional
class UnconfirmedUexPlacesTest {

  /** The UEX star system of the fixture; sorts before every other test's. */
  private static final String SYSTEM = "AAA Krtunconfirmed";

  /** A page that holds every waiting place of the test database. */
  private static final PageRequest ALL = PageRequest.of(0, 10_000);

  /** An age no other row of the test database reaches. */
  private static final Instant LONG_AGO =
      Instant.parse("2001-01-01T00:00:00Z").truncatedTo(ChronoUnit.SECONDS);

  @Autowired private UnconfirmedUexPlaces places;
  @Autowired private StarmapStorageProposals proposals;
  @Autowired private LocationService locationService;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository spaceStationRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void aLiveCityAndStationWithoutAnObject_wait_orderedBySystemAndName() {
    City city = city("Krt Wait B", true);
    SpaceStation station = station("Krt Wait A");
    City notLive = city("Krt Wait Gone", false);
    City placed = city("Krt Wait Placed", true);
    place("Krt Wait Depot", placed);

    List<StarmapUexPlaceDto> waiting = places.waiting(ALL).getContent();

    assertThat(waiting)
        .startsWith(
            new StarmapUexPlaceDto(
                StarmapPlaceKind.SPACE_STATION, station.getId(), "Krt Wait A", SYSTEM),
            new StarmapUexPlaceDto(StarmapPlaceKind.CITY, city.getId(), "Krt Wait B", SYSTEM));
    assertThat(waiting)
        .extracting(StarmapUexPlaceDto::id)
        .doesNotContain(notLive.getId(), placed.getId());
    assertThat(places.waiting(PageRequest.of(1, 1)).getContent())
        .extracting(StarmapUexPlaceDto::id)
        .containsExactly(city.getId());
  }

  @Test
  void aLinkedCity_isProposedInsteadOfWaiting_andNeitherOnceDismissed() {
    City city = city("Krt Wait Linked", true);
    UnconfirmedUexPlaces.Unconfirmed before = places.current();
    StarmapObject object = link(city);

    UnconfirmedUexPlaces.Unconfirmed linked = places.current();
    assertThat(linked.waiting()).isEqualTo(before.waiting() - 1);
    assertThat(linked.proposed()).isEqualTo(before.proposed() + 1);

    proposals.dismiss(seen(object));

    UnconfirmedUexPlaces.Unconfirmed dismissed = places.current();
    assertThat(dismissed.waiting()).isEqualTo(before.waiting() - 1);
    assertThat(dismissed.proposed()).isEqualTo(before.proposed());
  }

  @ParameterizedTest
  @ValueSource(strings = {"gone", "hidden by a review", "set hidden"})
  void aCityWhoseObjectCannotBeProposed_waits_untilItsProposalIsDismissed(String state) {
    City city = city("Krt Wait Lost", true);
    city.setStoragePlaceMissingSince(LONG_AGO);
    cityRepository.saveAndFlush(city);
    UnconfirmedUexPlaces.Unconfirmed before = places.current();
    StarmapObject object = link(city);
    switch (state) {
      case "gone" -> object.setP4kDeletedAt(Instant.now());
      case "set hidden" -> object.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN);
      default -> object.setP4kHiddenAt(Instant.now());
    }
    objectRepository.saveAndFlush(object);

    assertThat(places.current()).isEqualTo(before);
    assertThat(places.current().oldestSince()).contains(LONG_AGO);
    assertThat(places.waiting(ALL).getContent())
        .extracting(StarmapUexPlaceDto::id)
        .contains(city.getId());

    objectRepository.dismissStorageProposal(object.getId());

    assertThat(places.current().waiting()).isEqualTo(before.waiting() - 1);
  }

  @Test
  void theOldest_isTheLongestWaitingUnconfirmedPlace_ofEitherState() {
    City waiting = city("Krt Wait Old", true);
    waiting.setStoragePlaceMissingSince(LONG_AGO.plus(Duration.ofDays(1)));
    City proposed = city("Krt Wait Older", true);
    proposed.setStoragePlaceMissingSince(LONG_AGO);
    cityRepository.saveAllAndFlush(List.of(waiting, proposed));
    StarmapObject object = link(proposed);

    assertThat(places.current().oldestSince()).contains(LONG_AGO);

    proposals.dismiss(seen(object));

    assertThat(places.current().oldestSince()).contains(LONG_AGO.plus(Duration.ofDays(1)));
  }

  @Test
  void deletingAStoragePlace_letsItsCityAndStationWaitFromThenOn() {
    City city = city("Krt Wait Deleted", true);
    city.setStoragePlaceMissingSince(LONG_AGO);
    cityRepository.saveAndFlush(city);
    SpaceStation station = station("Krt Wait Deleted Port");
    station.setStoragePlaceMissingSince(LONG_AGO);
    spaceStationRepository.saveAndFlush(station);
    Location place = place("Krt Wait Deleted Depot", city);
    place.setSpaceStation(station);
    locationRepository.saveAndFlush(place);
    Instant before = Instant.now();

    locationService.deleteLocation(place.getId());

    assertThat(city.getStoragePlaceMissingSince()).isAfterOrEqualTo(before);
    assertThat(station.getStoragePlaceMissingSince()).isAfterOrEqualTo(before);
    assertThat(places.waiting(ALL).getContent())
        .extracting(StarmapUexPlaceDto::id)
        .contains(city.getId(), station.getId());
  }

  @NotNull
  private City city(@NotNull String name, boolean live) {
    City city = new City();
    city.setName(name);
    city.setStarSystemName(SYSTEM);
    city.setIsAvailableLive(live);
    return cityRepository.saveAndFlush(city);
  }

  @NotNull
  private SpaceStation station(@NotNull String name) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setStarSystemName(SYSTEM);
    station.setIsAvailableLive(true);
    return spaceStationRepository.saveAndFlush(station);
  }

  @NotNull
  private Location place(@NotNull String name, @NotNull City city) {
    Location place = TestPlaces.onOwnObject(new Location(), jdbc);
    place.setName(name);
    place.setCity(city);
    return locationRepository.saveAndFlush(place);
  }

  /**
   * Links a city to a new starmap object.
   *
   * @param city the city
   * @return the object
   */
  @NotNull
  private StarmapObject link(@NotNull City city) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("krt_wait_" + UUID.randomUUID());
    object.setP4kSyncedAt(Instant.now());
    objectRepository.saveAndFlush(object);
    assertThat(
            placeRows.manualLink(
                StarmapPlaceKind.CITY, city.getId(), object.getId(), true, null, false))
        .isTrue();
    return object;
  }
}
