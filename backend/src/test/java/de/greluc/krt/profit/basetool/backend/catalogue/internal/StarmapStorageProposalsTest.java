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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/**
 * The storage-place proposals (REQ-P4K-086): only a visible object, or one the game hides in the
 * starmap of a live system, with a registration of its own that players see and that holds no
 * impounded goods is proposed, never a redirect source, an object inside another with a
 * registration, nor an object that carries a place; an object a live city or space station links to
 * is proposed whatever the game registers there, once for both; a redirect target names the objects
 * whose storage it holds, and a dismissal is final and audited.
 */
@SpringBootTest
@Transactional
class StarmapStorageProposalsTest {

  /** The live UEX star system of the fixture; no other test uses it. */
  private static final String LIVE = "Krtproposals";

  /** A UEX star system that is not live; no other test uses it. */
  private static final String DEAD = "Krtproposalsdead";

  /** A page that holds every proposal of the test database. */
  private static final PageRequest ALL = PageRequest.of(0, 10_000);

  @Autowired private StarmapStorageProposals proposals;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private PlanetRepository planetRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository spaceStationRepository;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private LocationRepository locationRepository;
  @Autowired private AuditService auditService;

  private P4kStarmapFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new P4kStarmapFixtures(starSystemRepository, planetRepository, cityRepository);
    fixtures.starSystem(LIVE, true);
    fixtures.starSystem(DEAD, false);
  }

  @Test
  void aVisibleObjectWithARegistration_isProposedWithIt() {
    StarmapObject outpost = registered("Krt Prop Outpost", LIVE);
    outpost.setStorageSlots(2);
    outpost.setStorageLawful(false);
    objectRepository.saveAndFlush(outpost);

    StarmapStorageProposalDto proposal = proposalOf(outpost);

    assertThat(proposal.guid()).isEqualTo(outpost.getP4kUuid());
    assertThat(proposal.name()).isEqualTo("Krt Prop Outpost");
    assertThat(proposal.nameDe()).isEqualTo("Krt Prop Outpost (DE)");
    assertThat(proposal.starSystem()).isEqualTo(LIVE.toLowerCase(Locale.ROOT));
    assertThat(proposal.storage()).isEqualTo(new StarmapStorageDto(2, true, false, false));
    assertThat(proposal.sharedBy()).isEmpty();
  }

  @Test
  void anUnstatedFlag_doesNotKeepAnObjectFromBeingProposed() {
    StarmapObject outpost = registered("Krt Prop Unstated", LIVE);
    outpost.setStorageVisibleToPlayer(null);
    outpost.setStorageLawful(null);
    outpost.setStorageImpoundLocation(null);
    objectRepository.saveAndFlush(outpost);

    assertThat(proposalOf(outpost).storage()).isEqualTo(new StarmapStorageDto(1, null, null, null));
  }

  @Test
  void noRegistration_storageHiddenFromPlayers_orAnImpound_isNotProposed() {
    StarmapObject unregistered = stored("Krt Prop Bare", LIVE, null);
    StarmapObject hiddenFromPlayers = registered("Krt Prop Hidden Storage", LIVE);
    hiddenFromPlayers.setStorageVisibleToPlayer(false);
    StarmapObject impound = registered("Krt Prop Impound", LIVE);
    impound.setStorageImpoundLocation(true);
    objectRepository.saveAllAndFlush(List.of(hiddenFromPlayers, impound));
    StarmapObject control = registered("Krt Prop Control", LIVE);

    assertThat(proposedIds())
        .contains(control.getId())
        .doesNotContain(unregistered.getId(), hiddenFromPlayers.getId(), impound.getId());
  }

  @Test
  void anUnplacedOrHiddenByAnAdminObject_isNotProposed_unlessAnAdminSetsItVisible() {
    StarmapObject deadSystem = registered("Krt Prop Dead System", DEAD);
    StarmapObject unplaced = registered("Krt Prop Unplaced", LIVE);
    unplaced.setPositionX(null);
    unplaced.setPositionY(null);
    unplaced.setPositionZ(null);
    StarmapObject overridden = registered("Krt Prop Override", LIVE);
    overridden.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN);
    StarmapObject retired = registered("Krt Prop Retired", LIVE);
    retired.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    retired.setP4kDeletedAt(Instant.now());
    objectRepository.saveAllAndFlush(List.of(unplaced, overridden, retired));
    StarmapObject control = registered("Krt Prop Control", LIVE);

    assertThat(proposedIds())
        .contains(control.getId())
        .doesNotContain(deadSystem.getId(), unplaced.getId(), overridden.getId(), retired.getId());

    deadSystem.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    objectRepository.saveAndFlush(deadSystem);

    assertThat(proposedIds()).contains(deadSystem.getId());
  }

  @Test
  void anObjectTheGameHidesInTheStarmap_isProposedWhenPlacedInALiveSystem_flaggedHidden() {
    StarmapObject hidden = registered("Krt Prop Hidden", LIVE);
    hidden.setHideInStarmap(true);
    StarmapObject unstatedFlag = registered("Krt Prop Hidden Unstated", LIVE);
    unstatedFlag.setHideInStarmap(null);
    StarmapObject hiddenUnplaced = registered("Krt Prop Hidden Unplaced", LIVE);
    hiddenUnplaced.setHideInStarmap(true);
    hiddenUnplaced.setPositionX(null);
    hiddenUnplaced.setPositionY(null);
    hiddenUnplaced.setPositionZ(null);
    StarmapObject hiddenDead = registered("Krt Prop Hidden Dead", DEAD);
    hiddenDead.setHideInStarmap(true);
    StarmapObject hiddenByAdmin = registered("Krt Prop Hidden By Admin", LIVE);
    hiddenByAdmin.setHideInStarmap(true);
    hiddenByAdmin.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN);
    StarmapObject hiddenRetired = registered("Krt Prop Hidden Retired", LIVE);
    hiddenRetired.setHideInStarmap(true);
    hiddenRetired.setP4kDeletedAt(Instant.now());
    objectRepository.saveAllAndFlush(
        List.of(hidden, unstatedFlag, hiddenUnplaced, hiddenDead, hiddenByAdmin, hiddenRetired));
    StarmapObject control = registered("Krt Prop Control", LIVE);

    assertThat(proposalOf(hidden).hiddenInStarmap()).isTrue();
    assertThat(proposalOf(unstatedFlag).hiddenInStarmap()).isTrue();
    assertThat(proposalOf(control).hiddenInStarmap()).isFalse();
    assertThat(proposedIds())
        .doesNotContain(
            hiddenUnplaced.getId(),
            hiddenDead.getId(),
            hiddenByAdmin.getId(),
            hiddenRetired.getId());
    assertThat(proposals.isOpen(hidden)).isTrue();
    assertThat(proposals.isOpen(hiddenByAdmin)).isFalse();
  }

  @Test
  void anObjectInsideAnotherWithARegistration_isNotProposed_visibleOrHidden() {
    StarmapObject station = registered("Krt Prop Rest Stop", LIVE);
    StarmapObject wing = stored("Krt Prop Wing", LIVE, null);
    wing.setParentId(station.getId());
    StarmapObject clinic = registered("Krt Prop Clinic", LIVE);
    clinic.setParentId(wing.getId());
    clinic.setHideInStarmap(true);
    StarmapObject shop = registered("Krt Prop Shop", LIVE);
    shop.setParentId(station.getId());
    StarmapObject moon = stored("Krt Prop Moon", LIVE, null);
    StarmapObject facility = registered("Krt Prop Facility", LIVE);
    facility.setParentId(moon.getId());
    facility.setHideInStarmap(true);
    objectRepository.saveAllAndFlush(List.of(wing, clinic, shop, facility));

    assertThat(proposedIds())
        .contains(station.getId(), facility.getId())
        .doesNotContain(clinic.getId(), shop.getId());
    assertThat(proposals.isOpen(clinic)).isFalse();
  }

  @Test
  void aRedirectTarget_isProposedThroughItsOwnRegistration_namingItsLiveSources() {
    StarmapObject target = registered("Krt Prop Hub", LIVE);
    StarmapObject bay = registered("Krt Prop Bay", LIVE);
    bay.setStorageInventoryId(target.getId());
    StarmapObject apron = stored("Krt Prop Apron", LIVE, null);
    apron.setStorageInventoryId(target.getId());
    StarmapObject gone = stored("Krt Prop Gone", LIVE, null);
    gone.setStorageInventoryId(target.getId());
    gone.setP4kDeletedAt(Instant.now());
    StarmapObject bareTarget = stored("Krt Prop Bare Hub", LIVE, null);
    StarmapObject bareSource = registered("Krt Prop Bare Source", LIVE);
    bareSource.setStorageInventoryId(bareTarget.getId());
    objectRepository.saveAllAndFlush(List.of(bay, apron, gone, bareSource));

    assertThat(proposalOf(target).sharedBy())
        .extracting(StarmapObjectRefDto::id)
        .containsExactly(apron.getId(), bay.getId());
    assertThat(proposedIds()).doesNotContain(bay.getId(), bareTarget.getId(), bareSource.getId());
  }

  @Test
  void anObjectWithAStoragePlace_orLinkedByACityOrASpaceStationThatIsNotLive_isNotProposed() {
    StarmapObject placed = registered("Krt Prop Placed", LIVE);
    Location place = new Location();
    place.setName("Krt Prop Placed Depot");
    place.setId(placed.getId());
    locationRepository.saveAndFlush(place);
    StarmapObject cityObject = registered("Krt Prop City", LIVE);
    linkedCity("Krt Prop City", false, cityObject);
    StarmapObject stationObject = registered("Krt Prop Station", LIVE);
    linkedStation("Krt Prop Station", false, stationObject);
    StarmapObject control = registered("Krt Prop Control", LIVE);

    assertThat(proposedIds())
        .contains(control.getId())
        .doesNotContain(placed.getId(), cityObject.getId(), stationObject.getId());
  }

  @Test
  void anObjectALiveCityLinksTo_isProposedWithoutAPlayerStorage_andSharedWithItsStation() {
    StarmapObject object = stored("Krt Prop Landing Zone", DEAD, null);
    object.setHideInStarmap(true);
    objectRepository.saveAndFlush(object);
    SpaceStation station = linkedStation("Krt Prop UEX Station", true, object);
    City city = linkedCity("Krt Prop UEX City", true, object);

    assertThat(proposedIds()).containsOnlyOnce(object.getId());
    StarmapStorageProposalDto proposal = proposalOf(object);
    assertThat(proposal.storage()).isNull();
    assertThat(proposal.hiddenInStarmap()).isTrue();
    assertThat(proposal.uexPlaces())
        .containsExactly(
            new StarmapUexPlaceDto(StarmapPlaceKind.CITY, city.getId(), "Krt Prop UEX City", LIVE),
            new StarmapUexPlaceDto(
                StarmapPlaceKind.SPACE_STATION, station.getId(), "Krt Prop UEX Station", LIVE));
    assertThat(proposals.isOpen(object)).isTrue();
  }

  @Test
  void anObjectALiveCityLinksTo_isNotProposed_whenRetiredHiddenByAnAdminDismissedOrPlaced() {
    StarmapObject retired = stored("Krt Prop UEX Retired", LIVE, null);
    retired.setP4kDeletedAt(Instant.now());
    StarmapObject hidden = stored("Krt Prop UEX Hidden", LIVE, null);
    hidden.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN);
    StarmapObject dismissed = stored("Krt Prop UEX Dismissed", LIVE, null);
    StarmapObject placed = stored("Krt Prop UEX Placed", LIVE, null);
    objectRepository.saveAllAndFlush(List.of(retired, hidden));
    linkedCity("Krt Prop UEX Retired", true, retired);
    linkedCity("Krt Prop UEX Hidden", true, hidden);
    linkedCity("Krt Prop UEX Dismissed", true, dismissed);
    Location place = new Location();
    place.setId(placed.getId());
    place.setName("Krt Prop UEX Depot");
    place.setCity(linkedCity("Krt Prop UEX Placed", true, placed));
    locationRepository.saveAndFlush(place);
    assertThat(proposedIds()).contains(dismissed.getId());

    proposals.dismiss(seen(dismissed));

    assertThat(proposedIds())
        .doesNotContain(retired.getId(), hidden.getId(), dismissed.getId(), placed.getId());
  }

  @Test
  void theList_isOrderedBySystemThenName() {
    StarmapObject zeta = registered("Krt Prop Zeta", LIVE);
    StarmapObject alpha = registered("Krt Prop Alpha", LIVE);
    StarmapObject unnamed = registered("Krt Prop Unnamed", LIVE);
    unnamed.setName(null);
    unnamed.setClassName("Krt Prop Middle");
    objectRepository.saveAndFlush(unnamed);

    assertThat(proposedIds()).containsSubsequence(alpha.getId(), unnamed.getId(), zeta.getId());
  }

  @Test
  void aDismissedProposal_isGoneForGood_auditedOnce() {
    StarmapObject outpost = registered("Krt Prop Dismissed", LIVE);
    long before = proposals.openCount();

    proposals.dismiss(seen(outpost));

    assertThat(proposedIds()).doesNotContain(outpost.getId());
    assertThat(proposals.openCount()).isEqualTo(before - 1);
    assertThat(dismissals(outpost))
        .singleElement()
        .satisfies(e -> {
          assertThat(e.subjectLabel()).isEqualTo(outpost.getClassName());
          assertThat(e.details()).contains(outpost.getP4kUuid().toString());
        });
    assertThatThrownBy(() -> proposals.dismiss(seen(outpost)))
        .isInstanceOf(BusinessConflictException.class);
    assertThat(dismissals(outpost)).hasSize(1);
  }

  @Test
  void dismissingAnObjectWithoutAnOpenProposal_isAConflict_andAnUnknownObject_isNotFound() {
    StarmapObject bare = stored("Krt Prop Not Proposed", LIVE, null);
    StarmapObject invisible = registered("Krt Prop Invisible", DEAD);

    assertThatThrownBy(() -> proposals.dismiss(seen(bare)))
        .isInstanceOf(BusinessConflictException.class);
    assertThatThrownBy(() -> proposals.dismiss(seen(invisible)))
        .isInstanceOf(BusinessConflictException.class);
    assertThatThrownBy(
            () -> proposals.dismiss(new SeenStarmapObject(UUID.randomUUID(), UUID.randomUUID())))
        .isInstanceOf(NotFoundException.class);
    assertThat(dismissals(bare)).isEmpty();
    assertThat(dismissals(invisible)).isEmpty();
  }

  /**
   * Saves a UEX city and links it to an object.
   *
   * @param name the city's name
   * @param live whether UEX reports it available live
   * @param object the object
   * @return the city
   */
  @NotNull
  private City linkedCity(@NotNull String name, boolean live, @NotNull StarmapObject object) {
    City city = fixtures.city(name, LIVE, "Krt Prop Planet");
    city.setIsAvailableLive(live);
    cityRepository.saveAndFlush(city);
    assertThat(
            placeRows.manualLink(
                StarmapPlaceKind.CITY, city.getId(), object.getId(), true, null, false))
        .isTrue();
    return city;
  }

  /**
   * Saves a UEX space station and links it to an object.
   *
   * @param name the station's name
   * @param live whether UEX reports it available live
   * @param object the object
   * @return the station
   */
  @NotNull
  private SpaceStation linkedStation(
      @NotNull String name, boolean live, @NotNull StarmapObject object) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setStarSystemName(LIVE);
    station.setIsAvailableLive(live);
    spaceStationRepository.saveAndFlush(station);
    assertThat(
            placeRows.manualLink(
                StarmapPlaceKind.SPACE_STATION, station.getId(), object.getId(), true, null, false))
        .isTrue();
    return station;
  }

  /**
   * Stores a placed, unhidden object of a star system with a lawful one-slot registration that
   * players see.
   *
   * @param name the English name
   * @param system the UEX name of its star system
   * @return the stored object
   */
  @NotNull
  private StarmapObject registered(@NotNull String name, @NotNull String system) {
    return stored(name, system, 1);
  }

  /**
   * Stores a placed, unhidden object of a star system.
   *
   * @param name the English name
   * @param system the UEX name of its star system
   * @param slots the registration's slots, or {@code null} for none
   * @return the stored object
   */
  @NotNull
  private StarmapObject stored(
      @NotNull String name, @NotNull String system, @Nullable Integer slots) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName(name.replace(' ', '_'));
    object.setType("Outpost");
    object.setStarSystem(system.toLowerCase(Locale.ROOT));
    object.setName(name);
    object.setNameDe(name + " (DE)");
    object.setHideInStarmap(false);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setP4kSyncedAt(Instant.now());
    if (slots != null) {
      object.setStorageSlots(slots);
      object.setStorageVisibleToPlayer(true);
      object.setStorageLawful(true);
      object.setStorageImpoundLocation(false);
    }
    return objectRepository.saveAndFlush(object);
  }

  /**
   * Reads the ids of every open proposal, in list order.
   *
   * @return the ids
   */
  @NotNull
  private List<UUID> proposedIds() {
    return proposals.proposals(ALL).getContent().stream()
        .map(StarmapStorageProposalDto::id)
        .toList();
  }

  /**
   * Reads the open proposal of an object.
   *
   * @param object the object
   * @return its proposal
   */
  @NotNull
  private StarmapStorageProposalDto proposalOf(@NotNull StarmapObject object) {
    return proposals.proposals(ALL).getContent().stream()
        .filter(p -> p.id().equals(object.getId()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Reads the dismissal events of an object.
   *
   * @param object the object
   * @return its events
   */
  @NotNull
  private List<AuditEventDto> dismissals(@NotNull StarmapObject object) {
    return auditService
        .getEvents(
            AuditDomain.CATALOGUE,
            null,
            null,
            null,
            CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED,
            null,
            PageRequest.of(0, 50))
        .getContent()
        .stream()
        .filter(e -> object.getId().equals(e.subjectId()))
        .toList();
  }
}
