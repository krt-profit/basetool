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

package de.greluc.krt.profit.basetool.backend.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that the refinery-location picker uses the derived {@code hasRefineryTerminal} flag, not
 * UEX's {@code hasRefinery} claim, and excludes hidden locations (REQ-REFINERY-020).
 */
@SpringBootTest
@Transactional
public class LocationRepositoryRefineryTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private LocationRepository locationRepository;

  @Autowired private CityRepository cityRepository;

  @Autowired private SpaceStationRepository spaceStationRepository;

  /**
   * Persists a station-backed location.
   *
   * @param name station name; the location is named after it
   * @param uexClaim UEX's raw (untrusted) {@code has_refinery} flag
   * @param derived the reconciled {@code has_refinery_terminal} flag the picker reads
   * @return the persisted location
   */
  private Location saveStationLocation(String name, boolean uexClaim, boolean derived) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setHasRefinery(uexClaim);
    station.setHasRefineryTerminal(derived);
    spaceStationRepository.save(station);

    Location location = TestPlaces.onOwnObject(new Location(), jdbc);
    location.setName(name + " Loc");
    location.setSpaceStation(station);
    return locationRepository.save(location);
  }

  @Test
  public void testFindLocationsWithRefinery() {
    City city = new City();
    city.setName("Refinery City");
    city.setHasRefineryTerminal(true);
    cityRepository.save(city);

    Location cityLocation = TestPlaces.onOwnObject(new Location(), jdbc);
    cityLocation.setName("Refinery City Loc");
    cityLocation.setCity(city);
    locationRepository.save(cityLocation);

    Location stationLocation = saveStationLocation("Refinery Station", false, true);

    City plainCity = new City();
    plainCity.setName("Normal City");
    plainCity.setHasRefineryTerminal(false);
    cityRepository.save(plainCity);

    Location plainLocation = TestPlaces.onOwnObject(new Location(), jdbc);
    plainLocation.setName("Normal City Loc");
    plainLocation.setCity(plainCity);
    locationRepository.save(plainLocation);

    locationRepository.flush();

    List<Location> refineries = locationRepository.findLocationsWithRefinery();

    assertTrue(refineries.contains(cityLocation));
    assertTrue(refineries.contains(stationLocation));
    assertFalse(refineries.contains(plainLocation));
  }

  @Test
  public void testUexClaimFalseButRefineryTerminalPresentIsIncluded() {
    Location micL5 = saveStationLocation("MIC-L5 Modern Icarus Station", false, true);
    locationRepository.flush();

    assertTrue(locationRepository.findLocationsWithRefinery().contains(micL5));
  }

  @Test
  public void testUexClaimTrueWithoutRefineryTerminalIsExcluded() {
    Location bogus = saveStationLocation("People's Service Station Alpha", true, false);
    locationRepository.flush();

    assertFalse(locationRepository.findLocationsWithRefinery().contains(bogus));
  }

  @Test
  public void testHiddenStationBackedRefineryIsExcluded() {
    Location hidden = saveStationLocation("Hidden Refinery Station", false, true);
    hidden.setHidden(true);
    locationRepository.save(hidden);
    locationRepository.flush();

    assertFalse(locationRepository.findLocationsWithRefinery().contains(hidden));
  }

  @Test
  public void testHiddenCityBackedRefineryIsExcluded() {
    City city = new City();
    city.setName("Hidden Refinery City");
    city.setHasRefineryTerminal(true);
    cityRepository.save(city);

    Location hidden = TestPlaces.onOwnObject(new Location(), jdbc);
    hidden.setName("Hidden Refinery City Loc");
    hidden.setCity(city);
    hidden.setHidden(true);
    locationRepository.save(hidden);
    locationRepository.flush();

    assertFalse(locationRepository.findLocationsWithRefinery().contains(hidden));
  }

  @Test
  public void testVisibleRefineryIsStillOfferedAlongsideAHiddenOne() {
    Location visible = saveStationLocation("Visible Refinery Station", false, true);
    Location hidden = saveStationLocation("Suppressed Refinery Station", false, true);
    hidden.setHidden(true);
    locationRepository.save(hidden);
    locationRepository.flush();

    List<Location> refineries = locationRepository.findLocationsWithRefinery();

    assertTrue(refineries.contains(visible));
    assertFalse(refineries.contains(hidden));
  }
}
