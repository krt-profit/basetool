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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for the personal-hangar queries of {@link ShipRepository} against real
 * Postgres: the multi-key ordering and the server-side search (REQ-HANGAR-002), the bulk home
 * location and the fitted reset the relocation lock narrows (REQ-PATCH-023), and of {@link
 * ShipOwnershipRepository}.
 */
@SpringBootTest
@Transactional
class ShipRepositoryPersonalHangarTest {

  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipOwnershipRepository ownerships;

  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private JdbcTemplate jdbc;

  private User owner;
  private User otherOwner;

  private ShipType avenger;
  private ShipType gladius;
  private ShipType cutlass;
  private Location area18;
  private Location orison;

  @BeforeEach
  void setUp() {
    owner = newUser("owner-773");
    otherOwner = newUser("other-773");

    Manufacturer aegis = newManufacturer("Aegis-773", "AE773");
    Manufacturer drake = newManufacturer("Drake-773", "DR773");

    avenger = newShipType("Avenger-773", aegis);
    gladius = newShipType("Gladius-773", aegis);
    cutlass = newShipType("Cutlass-773", drake);

    area18 = newLocation("Area18-773");
    orison = newLocation("Orison-773");
  }

  @Test
  void findByOwnerIdFiltered_ordersByTheFullMultiKeyComparator() {
    saveShip("s-D", avenger, "120", false, area18);
    saveShip("s-H", cutlass, "LTI", false, area18);
    saveShip("s-A2", avenger, "LTI", true, area18);
    saveShip("s-F", avenger, "0", false, area18);
    saveShip("s-B", avenger, "LTI", true, orison);
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-E", avenger, "30", false, area18);
    saveShip("s-C", avenger, "LTI", false, area18);
    saveShip("s-G", gladius, "LTI", false, area18);

    Page<Ship> page =
        shipRepository.findByOwnerIdFiltered(
            owner.getId(), null, null, null, null, null, null, PageRequest.of(0, 50));

    assertThat(page.getContent().stream().map(Ship::getName))
        .containsExactly("s-A", "s-A2", "s-C", "s-B", "s-D", "s-E", "s-F", "s-G", "s-H");
  }

  @Test
  void findByOwnerIdFiltered_searchMatchesShipTypeOrManufacturerNameCaseInsensitively() {
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-G", gladius, "LTI", false, area18);
    saveShip("s-H", cutlass, "LTI", false, area18);

    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(),
                    "cutlass-773",
                    null,
                    null,
                    null,
                    null,
                    null,
                    PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("s-H");

    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(), "AEGIS-773", null, null, null, null, null, PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("s-A", "s-G");

    assertThat(
            shipRepository.findByOwnerIdFiltered(
                owner.getId(), null, null, null, null, null, null, PageRequest.of(0, 50)))
        .hasSize(3);
  }

  @Test
  void findIdsByOwnerId_listsTheOwnersShipsOnly() {
    Ship first = saveShip("s-A", avenger, "LTI", true, area18);
    Ship second = saveShip("s-G", gladius, "LTI", false, orison);
    saveShipFor(otherOwner, "s-O", cutlass, "LTI", false, area18);

    assertThat(ownerships.findIdsByOwnerId(owner.getId()))
        .containsExactlyInAnyOrder(first.getId(), second.getId());
  }

  /** The fitted filter narrows the page and its count, and combines with the search term. */
  @Test
  void findByOwnerIdFiltered_fittedFilterNarrowsPageAndCount() {
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-C", avenger, "LTI", false, area18);
    saveShip("s-G", gladius, "LTI", true, area18);
    saveShip("s-H", cutlass, "LTI", false, area18);

    Page<Ship> fitted =
        shipRepository.findByOwnerIdFiltered(
            owner.getId(), null, true, null, null, null, null, PageRequest.of(0, 1));
    assertThat(fitted.getTotalElements()).isEqualTo(2L);
    assertThat(fitted.getContent().stream().map(Ship::getName)).containsExactly("s-A");

    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(), null, false, null, null, null, null, PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("s-C", "s-H");

    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(),
                    "aegis-773",
                    false,
                    null,
                    null,
                    null,
                    null,
                    PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("s-C");
  }

  /**
   * The origin filter reads the effective origin: a ship an import locked counts as pledged, never
   * as the origin it stores (REQ-HANGAR-017).
   */
  @Test
  void findByOwnerIdFiltered_originFilterReadsTheEffectiveOrigin() {
    saveShip("s-unknown", avenger, "LTI", false, area18);
    Ship inGame = saveShip("s-in-game", avenger, "LTI", false, area18);
    inGame.setOrigin(ShipOrigin.IN_GAME);
    Ship pledged = saveShip("s-pledged", avenger, "LTI", false, area18);
    pledged.setOrigin(ShipOrigin.PLEDGE);
    Ship locked = saveShip("s-locked", avenger, "LTI", false, area18);
    locked.setOriginLocked(true);
    saveShipFor(otherOwner, "s-foreign", avenger, "LTI", false, area18);
    shipRepository.flush();

    assertThat(originNames(ShipOrigin.UNKNOWN)).containsExactly("s-unknown");
    assertThat(originNames(ShipOrigin.IN_GAME)).containsExactly("s-in-game");
    assertThat(originNames(ShipOrigin.PLEDGE)).containsExactlyInAnyOrder("s-locked", "s-pledged");
    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(),
                    null,
                    null,
                    ShipOrigin.UNKNOWN,
                    null,
                    null,
                    null,
                    PageRequest.of(0, 1))
                .getTotalElements())
        .isEqualTo(1L);
  }

  /**
   * The location filter narrows the page, its count and the readiness to one storage place, a
   * loaner at its own, combines with the other filters and lists nothing for an unknown place
   * (REQ-HANGAR-045).
   */
  @Test
  void theLocationFilterNarrowsPageCountAndReadiness() {
    saveShip("s-area-ready", avenger, "LTI", true, area18);
    saveShip("s-area-open", gladius, "LTI", false, area18);
    saveShip("s-orison", cutlass, "LTI", true, orison);
    saveShip("s-nowhere", cutlass, "LTI", true, null);
    saveShipFor(otherOwner, "s-foreign", avenger, "LTI", true, area18);

    Page<Ship> firstAtArea18 =
        shipRepository.findByOwnerIdFiltered(
            owner.getId(), null, null, null, null, null, area18.getId(), PageRequest.of(0, 1));

    assertThat(firstAtArea18.getTotalElements()).isEqualTo(2L);
    assertThat(shipsAt(area18.getId(), null, null)).containsExactly("s-area-ready", "s-area-open");
    assertThat(shipsAt(area18.getId(), "gladius", null)).containsExactly("s-area-open");
    assertThat(shipsAt(area18.getId(), null, true)).containsExactly("s-area-ready");
    assertThat(shipsAt(UUID.randomUUID(), null, null)).isEmpty();
    ShipReadinessDto readiness = shipRepository.readinessOf(owner.getId(), area18.getId());
    assertThat(readiness.total()).isEqualTo(2L);
    assertThat(readiness.fitted()).isEqualTo(1L);
  }

  /**
   * The location filter offers each place the owner's entries lie at once, by name, and leaves out
   * a place only a hidden loaner lies at unless the hidden ones are read (REQ-HANGAR-045).
   */
  @Test
  void findLocationsByOwnerId_listsThePlacesOfTheOwnersEntries() {
    saveShip("s-A", avenger, "LTI", true, orison);
    saveShip("s-B", gladius, "LTI", true, area18);
    saveShip("s-C", cutlass, "LTI", true, area18);
    saveShip("s-nowhere", cutlass, "LTI", true, null);
    Location foreign = newLocation("Foreign-773");
    saveShipFor(otherOwner, "s-foreign", avenger, "LTI", true, foreign);

    LocationReferenceDto atArea18 = new LocationReferenceDto(area18.getId(), area18.getName());
    LocationReferenceDto atOrison = new LocationReferenceDto(orison.getId(), orison.getName());
    assertThat(shipRepository.findLocationsByOwnerId(owner.getId(), false))
        .containsExactly(atArea18, atOrison);
    assertThat(shipRepository.findLocationsByOwnerId(owner.getId(), null))
        .containsExactly(atArea18, atOrison);
    assertThat(shipRepository.findLocationsByOwnerId(owner.getId(), true)).isEmpty();
  }

  private List<String> shipsAt(UUID locationId, String search, Boolean fittedFilter) {
    return shipRepository
        .findByOwnerIdFiltered(
            owner.getId(),
            search,
            fittedFilter,
            null,
            null,
            null,
            locationId,
            PageRequest.of(0, 50))
        .getContent()
        .stream()
        .map(Ship::getName)
        .toList();
  }

  private List<String> originNames(ShipOrigin origin) {
    return shipRepository
        .findByOwnerIdFiltered(
            owner.getId(), null, null, origin, null, null, null, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .map(Ship::getName)
        .toList();
  }

  /** The readiness counts only the owner's ships, and a hangar without ships reads zero. */
  @Test
  void readinessOf_countsTheOwnersShipsAndTheFittedOnes() {
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-C", avenger, "LTI", false, area18);
    saveShip("s-G", gladius, "LTI", true, area18);
    saveShipFor(otherOwner, "s-foreign", cutlass, "LTI", true, area18);

    ShipReadinessDto mine = shipRepository.readinessOf(owner.getId(), null);

    assertThat(mine.total()).isEqualTo(3L);
    assertThat(mine.fitted()).isEqualTo(2L);
    ShipReadinessDto none = shipRepository.readinessOf(UUID.randomUUID(), null);
    assertThat(none.total()).isZero();
    assertThat(none.fitted()).isZero();
  }

  /**
   * A concept ship counts in no readiness: not in the summary, and listed only without the fitted
   * segment (REQ-HANGAR-002, REQ-HANGAR-016).
   */
  @Test
  void aConceptShipCountsInNoReadinessAndOnlyUnderAll() {
    ShipType kraken = conceptShipType("Kraken-773");
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-C", avenger, "LTI", false, area18);
    saveShip("s-K", kraken, "LTI", false, area18);
    saveShip("s-K-fitted", kraken, "LTI", true, area18);

    ShipReadinessDto mine = shipRepository.readinessOf(owner.getId(), null);

    assertThat(mine.total()).isEqualTo(2L);
    assertThat(mine.fitted()).isEqualTo(1L);
    assertThat(ownShipsFitted(true)).containsExactly("s-A");
    assertThat(ownShipsFitted(false)).containsExactly("s-C");
    assertThat(ownShipsFitted(null)).containsExactlyInAnyOrder("s-A", "s-C", "s-K", "s-K-fitted");
  }

  /** The officer's fitted reset skips a concept ship (REQ-HANGAR-007). */
  @Test
  void resetAllFittedScoped_skipsAConceptShip() {
    ShipType kraken = conceptShipType("Kraken-reset-773");
    Ship ready = saveShip("s-A", avenger, "LTI", true, area18);
    Ship held = saveShip("s-K", kraken, "LTI", true, area18);
    shipRepository.flush();

    assertThat(
            shipRepository.countFittedByOwnerScoped(true, null, Set.of(), Set.of(), null).stream()
                .filter(row -> row.getOwnerId().equals(owner.getId()))
                .mapToLong(ShipRepository.OwnerShipCount::getShipCount)
                .sum())
        .isEqualTo(1L);
    shipRepository.resetAllFittedScoped(true, null, Set.of(), Set.of(), null);

    assertThat(fitted(ready)).isFalse();
    assertThat(fitted(held)).isTrue();
  }

  private List<String> ownShipsFitted(Boolean fittedFilter) {
    return shipRepository
        .findByOwnerIdFiltered(
            owner.getId(), null, fittedFilter, null, null, null, null, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .map(Ship::getName)
        .toList();
  }

  private ShipType conceptShipType(String name) {
    ShipType type = shipTypeRepository.saveAndFlush(newShipType(name, null));
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        type.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    return shipTypeRepository.findById(type.getId()).orElseThrow();
  }

  @Test
  void findByOwnerIdFiltered_paginatesAcrossTheWholeOrderedSet() {
    saveShip("s-A", avenger, "LTI", true, area18);
    saveShip("s-A2", avenger, "LTI", true, area18);
    saveShip("s-C", avenger, "LTI", false, area18);
    saveShip("s-D", avenger, "120", false, area18);
    saveShip("s-F", avenger, "0", false, area18);

    Page<Ship> first =
        shipRepository.findByOwnerIdFiltered(
            owner.getId(), null, null, null, null, null, null, PageRequest.of(0, 2));
    assertThat(first.getTotalElements()).isEqualTo(5L);
    assertThat(first.getTotalPages()).isEqualTo(3);
    assertThat(first.getContent().stream().map(Ship::getName)).containsExactly("s-A", "s-A2");

    Page<Ship> second =
        shipRepository.findByOwnerIdFiltered(
            owner.getId(), null, null, null, null, null, null, PageRequest.of(1, 2));
    assertThat(second.getContent().stream().map(Ship::getName)).containsExactly("s-C", "s-D");
  }

  @Test
  void findByOwnerIdFiltered_isPerUserIsolated() {
    saveShip("mine", avenger, "LTI", true, area18);
    saveShipFor(otherOwner, "theirs", avenger, "LTI", true, area18);

    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    owner.getId(), null, null, null, null, null, null, PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("mine");
    assertThat(
            shipRepository
                .findByOwnerIdFiltered(
                    otherOwner.getId(), null, null, null, null, null, null, PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(Ship::getName))
        .containsExactly("theirs");
  }

  @Test
  void searchFilters_treatPercentAndUnderscoreLiterally() {
    Manufacturer maker = newManufacturer("LikeMaker-773", "LM773");
    ShipType percent = newShipType("Lit%Hull-773", maker);
    ShipType plain = newShipType("LitXHull-773", maker);
    ShipType underscore = newShipType("Lit_Hull-773", maker);
    ShipType other = newShipType("LitYHull-773", maker);
    saveShip("s-pct", percent, "LTI", false, area18);
    saveShip("s-plain", plain, "LTI", false, area18);
    saveShip("s-und", underscore, "LTI", false, area18);
    saveShip("s-other", other, "LTI", false, area18);

    assertThat(ownShips("lit\\%hull")).containsExactly("s-pct");
    assertThat(ownShips("lit\\_hull")).containsExactly("s-und");
    assertThat(ownShips("litxh")).containsExactly("s-plain");
    assertThat(overviewTypes("lit\\%hull")).containsExactly(percent);
    assertThat(overviewTypes("lit\\_hull")).containsExactly(underscore);
    assertThat(overviewTypes("litxh")).containsExactly(plain);
  }

  private List<String> ownShips(String escapedFragment) {
    return shipRepository
        .findByOwnerIdFiltered(
            owner.getId(), escapedFragment, null, null, null, null, null, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .map(Ship::getName)
        .toList();
  }

  private List<Object> overviewTypes(String escapedFragment) {
    return shipRepository
        .countShipsByType(true, null, Set.of(), escapedFragment, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .<Object>map(ShipRepository.ShipTypeCounts::shipType)
        .toList();
  }

  /** The bulk home location moves only the owner's ships and advances each one's version. */
  @Test
  void setLocationForOwner_movesTheOwnersShipsAndAdvancesTheirVersion() {
    Ship mine = saveShip("s-A", avenger, "LTI", false, area18);
    Ship theirs = saveShipFor(otherOwner, "s-B", avenger, "LTI", false, area18);
    shipRepository.flush();
    Long staleVersion = mine.getVersion();
    Long foreignVersion = theirs.getVersion();

    int updated = shipRepository.setLocationForOwner(owner.getId(), orison);

    Ship moved = shipRepository.findById(mine.getId()).orElseThrow();
    assertThat(updated).isEqualTo(1);
    assertThat(moved.getLocation().getId()).isEqualTo(orison.getId());
    assertThat(moved.getVersion()).isEqualTo(staleVersion + 1);
    assertThat(shipRepository.findById(theirs.getId()).orElseThrow().getVersion())
        .isEqualTo(foreignVersion);
    assertThatThrownBy(() ->
            OptimisticLock.checkOptionalClient(
                moved.getVersion(), staleVersion, Ship.class, moved.getId()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  /**
   * A fitted reset leaves out the locked owner's ships from before the cutoff and clears the rest;
   * without a cutoff it leaves out nothing.
   */
  @Test
  void resetAllFittedScoped_leavesOutTheLockedOwnersShipsFromBeforeTheCutoff() {
    Instant cutoff = Instant.parse("2000-01-01T00:00:00Z");
    Ship old = saveShip("s-old", avenger, "LTI", true, area18);
    Ship young = saveShip("s-young", avenger, "LTI", true, area18);
    Ship foreign = saveShipFor(otherOwner, "s-foreign", avenger, "LTI", true, area18);
    shipRepository.flush();
    jdbc.update(
        "UPDATE ship SET created_at = ? WHERE id IN (?, ?)",
        Timestamp.from(Instant.parse("1999-06-01T00:00:00Z")),
        old.getId(),
        foreign.getId());

    shipRepository.resetAllFittedScoped(true, null, Set.of(), Set.of(owner.getId()), cutoff);

    assertThat(fitted(old)).isTrue();
    assertThat(fitted(young)).isFalse();
    assertThat(fitted(foreign)).isFalse();

    shipRepository.resetAllFittedScoped(true, null, Set.of(), Set.of(), null);

    assertThat(fitted(old)).isFalse();
  }

  private boolean fitted(Ship ship) {
    return shipRepository.findById(ship.getId()).orElseThrow().isFitted();
  }

  private User newUser(String username) {
    User u = new User();
    u.setId(UUID.randomUUID());
    u.setUsername(username);
    return userRepository.save(u);
  }

  private Manufacturer newManufacturer(String name, String abbreviation) {
    Manufacturer m = new Manufacturer();
    m.setName(name);
    m.setAbbreviation(abbreviation);
    return manufacturerRepository.save(m);
  }

  private ShipType newShipType(String name, Manufacturer manufacturer) {
    ShipType t = new ShipType();
    t.setName(name);
    t.setManufacturer(manufacturer);
    return shipTypeRepository.save(t);
  }

  private Location newLocation(String name) {
    Location l = new Location();
    l.setName(name);
    return locationRepository.save(TestPlaces.onOwnObject(l, jdbc));
  }

  private Ship saveShip(
      String name, ShipType type, String insurance, boolean fitted, Location loc) {
    return saveShipFor(owner, name, type, insurance, fitted, loc);
  }

  private Ship saveShipFor(
      User shipOwner, String name, ShipType type, String insurance, boolean fitted, Location loc) {
    Ship s = new Ship();
    s.setName(name);
    s.setShipType(type);
    s.setInsurance(insurance);
    s.setFitted(fitted);
    s.setLocation(loc);
    s.setOwner(shipOwner);
    return shipRepository.save(s);
  }
}
