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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetviewImportResponseDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarConceptMarks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportChoicesDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.verification.VerificationMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/** Covers what each change of a hangar ship does to its loadouts (REQ-LOADOUT-019). */
@SpringBootTest
@Transactional
class ShipLoadoutEffectsTest {

  /** The live time of the patch wipe here, before every other test's dated ships. */
  private static final Instant WIPE_LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");

  @Autowired private LoadoutService service;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutShareService shares;
  @Autowired private ShareLookup lookup;
  @Autowired private LoadoutMarksService marks;
  @Autowired private HangarService hangarService;
  @Autowired private HangarImportService fleetImport;
  @Autowired private HangarConceptMarks conceptMarks;
  @Autowired private List<ShipTypeStatusObserver> statusObservers;
  @Autowired private HangarLoanerVisibility loanerVisibility;
  @Autowired private ShipPatchWipe patchWipe;
  @Autowired private ShipRepository ships;
  @Autowired private CityRepository cities;
  @Autowired private LocationRepository locations;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private LoadoutFixtures fixtures;
  private HangarFixtures hangar;
  private ShipType type;
  private User member;
  private Ship ship;
  private LoadoutDto active;

  @BeforeEach
  void seed() {
    fixtures = LoadoutFixtures.of(context);
    hangar = HangarFixtures.of(context).withTag("ShipEffects" + UUID.randomUUID());
    type = fixtures.withPorts(hangar.shipType("Gladius", true));
    member = hangar.user("member");
    ship = hangar.ship(member, type);
    active = equipped(ship, "Escort");
    create(ship, "Racing");
  }

  @Test
  void aTypeChange_clearsTheMark_andKeepsLoadoutsEntriesAndNotes() {
    ShipType other = fixtures.withPorts(hangar.shipType("Arrow", true));

    hangarService.updateShip(member.getId(), ship.getId(), request(ship, other, "Renamed"));
    entityManager.flush();

    assertKept(ship, 2);
    assertThat(activeLoadouts.of(ship.getId()).loadoutId()).isNull();
    assertThat(activeLoadouts.of(ship.getId()).activeVersion()).isEqualTo(2);
    assertThat(details("HANGAR_SHIP_UPDATED"))
        .singleElement()
        .asString()
        .contains("shipType")
        .endsWith("loadouts=2 activeMarks=1 shares=0");
  }

  @Test
  void aTypeChange_tellsTheOwnersOpenPages() {
    ShipType other = fixtures.withPorts(hangar.shipType("Arrow", true));
    clearInvocations(publisher);

    hangarService.updateShip(member.getId(), ship.getId(), request(ship, other, "Renamed"));

    assertAnnounced(times(1));
  }

  @Test
  void anEditThatKeepsTheType_announcesNoLoadoutChange() {
    clearInvocations(publisher);

    hangarService.updateShip(member.getId(), ship.getId(), request(ship, type, "Renamed"));

    assertAnnounced(never());
  }

  @ParameterizedTest
  @CsvSource({
    "FLIGHT_READY, CONCEPT_SHIP, 1",
    "CONCEPT_SHIP, FLIGHT_READY, 1",
    "IN_PRODUCTION, NOT_IN_GAME, 1",
    "IN_CONCEPT, IN_PRODUCTION, 0"
  })
  void aConceptMarkSetOrLifted_tellsTheOwnersOpenPages(
      ShipTypeStatus from, ShipTypeStatus to, int announcements) {
    clearInvocations(publisher);
    List<ShipTypeStatusChange> changes = List.of(new ShipTypeStatusChange(type.getId(), from, to));

    statusObservers.forEach(observer -> observer.typeStatusesChanged(changes));

    assertAnnounced(times(announcements));
  }

  @Test
  void anEditThatKeepsTheType_andAHomeLocation_leaveTheMark() {
    hangarService.updateShip(member.getId(), ship.getId(), request(ship, type, "Renamed"));
    hangarService.setHomeLocationForMyShips(member.getId(), homeLocation());
    entityManager.flush();
    entityManager.clear();

    assertKept(ship, 2);
    assertThat(activeLoadouts.of(ship.getId()).loadoutId()).isEqualTo(active.id());
    assertThat(details("HANGAR_SHIP_UPDATED"))
        .singleElement()
        .asString()
        .doesNotContain("loadouts");
  }

  @Test
  void aFleetImportThatRunsAgain_leavesLoadoutsAndMark() {
    byte[] fleet =
        "[{\"name\":\"%s\",\"shipname\":\"\",\"type\":\"ship\"}]"
            .formatted(type.getName())
            .getBytes(StandardCharsets.UTF_8);

    FleetviewImportResponseDto result =
        fleetImport.importShips(
            member.getId(),
            new MockMultipartFile("file", "fleet.json", "application/json", fleet),
            HangarImportChoicesDto.NONE);
    entityManager.flush();
    entityManager.clear();

    assertThat(result.duplicateCount()).isEqualTo(1);
    assertThat(result.importedCount()).isZero();
    assertKept(ship, 2);
    assertThat(activeLoadouts.of(ship.getId()).loadoutId()).isEqualTo(active.id());
  }

  @Test
  void aConceptMark_clearsTheMark_andLeavesTheLoadoutsDormant() {
    conceptMarks.typeStatusesChanged(
        List.of(
            new ShipTypeStatusChange(
                type.getId(), ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP)));
    hangar.markConcept(type);
    entityManager.flush();
    entityManager.clear();

    assertKept(ship, 2);
    ShipLoadoutsDto dormant = service.view(member.getId(), ship.getId());
    assertThat(dormant.carriesLoadouts()).isFalse();
    assertThat(dormant.active().loadoutId()).isNull();
    assertThat(details("HANGAR_SHIP_UPDATED"))
        .singleElement()
        .asString()
        .endsWith("cause=CONCEPT_MARK loadouts=2 activeMarks=1 shares=0");
  }

  @Test
  void aMissingPortTree_leavesTheLoadoutsDormant_andTheMark() {
    fixtures.dropPorts(type);
    entityManager.clear();

    assertKept(ship, 2);
    ShipLoadoutsDto dormant = service.view(member.getId(), ship.getId());
    assertThat(dormant.carriesLoadouts()).isFalse();
    assertThat(dormant.active().loadoutId()).isEqualTo(active.id());
  }

  @Test
  void aDeletedShip_takesItsLoadoutsAlong_andTheEventNamesTheirNumber() {
    int rows = fixtures.audits(member.getId()).size();

    hangarService.deleteShip(member.getId(), ship.getId());
    entityManager.flush();

    assertGone(ship, active);
    assertThat(details("HANGAR_SHIP_DELETED"))
        .containsExactly("detachedUnits=0 loadouts=2 activeMarks=1 shares=0");
    assertThat(fixtures.audits(member.getId())).hasSize(rows);
  }

  @Test
  void aDeletedShipWithoutLoadouts_isRecordedWithoutNumbers() {
    Ship bare = hangar.ship(member, type);

    hangarService.deleteShip(member.getId(), bare.getId());

    assertThat(details("HANGAR_SHIP_DELETED")).containsExactly("detachedUnits=0");
  }

  @Test
  void anEmptiedHangar_takesEveryLoadoutAlong() {
    Ship second = hangar.ship(member, type);
    LoadoutDto other = equipped(second, "Escort");

    hangarService.deleteAllShipsForUser(member.getId());
    entityManager.flush();

    assertGone(ship, active);
    assertGone(second, other);
    assertThat(details("HANGAR_EMPTIED"))
        .containsExactly("ships=2 detachedUnits=0 loadouts=3 activeMarks=2 shares=0");
  }

  @Test
  void aWipedShip_takesItsLoadoutsAlong() {
    Ship wiped = hangar.ship(member, type, details -> details.setOrigin(ShipOrigin.IN_GAME));
    jdbc.update(
        "UPDATE ship SET created_at = ? WHERE id = ?",
        java.sql.Timestamp.from(WIPE_LIVE_AT.minusSeconds(1)),
        wiped.getId());
    LoadoutDto gone = equipped(wiped, "Escort");
    UUID patchChange = UUID.randomUUID();

    patchWipe.wipe(WIPE_LIVE_AT, patchChange, "0.1");
    entityManager.flush();

    assertGone(wiped, gone);
    assertKept(ship, 2);
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'HANGAR_SHIPS_WIPED_BY_PATCH'"
                    + " AND subject_id = ?",
                String.class,
                patchChange))
        .endsWith("loadouts=1 activeMarks=1 shares=0");
  }

  @Test
  void aLoanersLoadouts_stayWhileItIsHidden_goWhenItEnds_andAReturningOneStartsAfresh() {
    ShipType concept = hangar.shipType("Kraken", false);
    LoanerMatrixFixture.reset(context)
        .apply(
            new String[][] {{"Kraken", "Gladius"}},
            Map.of("Kraken", List.of(concept), "Gladius", List.of(type)));
    User pledger = hangar.user("pledger");
    Ship pledged = hangarService.addShip(pledger.getId(), request(null, concept, null));
    Ship loaner = loanerOf(pledger);
    LoadoutDto kept = equipped(loaner, "Escort");
    LoadoutShareDto share = shares.share(pledger.getId(), kept.id());

    loanerVisibility.setHidden(pledger.getId(), loaner.getId(), true);
    assertThat(activeLoadouts.of(loaner.getId()).loadoutId()).isEqualTo(kept.id());
    assertKept(loaner, 1);

    hangarService.deleteShip(pledger.getId(), pledged.getId());
    entityManager.flush();
    assertGone(loaner, kept);
    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
                    + " AND target_user_id = ? ORDER BY occurred_at, id",
                String.class,
                pledger.getId()))
        .last()
        .asString()
        .endsWith("loadouts=1 activeMarks=1 shares=1");
    assertThatThrownBy(() -> lookup.open(share.code(), member.getId()))
        .isInstanceOf(NotFoundException.class);

    hangarService.addShip(pledger.getId(), request(null, concept, null));
    assertThat(service.view(pledger.getId(), loanerOf(pledger).getId()).loadouts()).isEmpty();
  }

  @Test
  void theMarksOfAPage_nameOwnShipsWithLoadouts_andCountAll() {
    Ship bare = hangar.ship(member, type);
    Ship elsewhere = hangar.ship(member, type);
    create(elsewhere, "Other page");
    User stranger = hangar.user("stranger");
    Ship foreign = hangar.ship(stranger, type);
    create(foreign, "Foreign");
    entityManager.flush();

    LoadoutMarksDto page =
        marks.of(member.getId(), List.of(ship.getId(), bare.getId(), foreign.getId()));

    assertThat(page)
        .isEqualTo(
            new LoadoutMarksDto(
                3, List.of(new ShipLoadoutMark(ship.getId(), 2, active.id(), active.name()))));
    assertThat(marks.of(member.getId(), List.of(elsewhere.getId())).ships())
        .containsExactly(new ShipLoadoutMark(elsewhere.getId(), 1, null, null));
  }

  private void assertKept(Ship kept, int loadouts) {
    assertThat(rows("ship_loadout", kept)).isEqualTo(loadouts);
    assertThat(rowsBelow("ship_loadout_entry", kept)).isEqualTo(1);
    assertThat(rowsBelow("ship_loadout_note", kept)).isEqualTo(1);
  }

  private void assertGone(Ship gone, LoadoutDto loadout) {
    assertThat(rows("ship_loadout", gone)).isZero();
    assertThat(rows("ship_active_loadout", gone)).isZero();
    for (String table : List.of("ship_loadout_entry", "ship_loadout_note")) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM " + table + " WHERE loadout_id = ?",
                  Integer.class,
                  loadout.id()))
          .as(table)
          .isZero();
    }
  }

  private int rows(String table, Ship of) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM " + table + " WHERE ship_id = ?", Integer.class, of.getId()));
  }

  private int rowsBelow(String table, Ship of) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM "
                + table
                + " WHERE loadout_id IN (SELECT id FROM ship_loadout WHERE ship_id = ?)",
            Integer.class,
            of.getId()));
  }

  private List<String> details(String eventType) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = ? AND target_user_id = ?",
        String.class,
        eventType,
        member.getId());
  }

  private Ship loanerOf(User owner) {
    entityManager.flush();
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
            UUID.class,
            owner.getId());
    return ships.findById(Objects.requireNonNull(id)).orElseThrow();
  }

  private UUID homeLocation() {
    City city = new City();
    city.setName("ShipEffects " + UUID.randomUUID());
    Location location = TestPlaces.onOwnObject(new Location(), jdbc);
    location.setName("ShipEffects " + UUID.randomUUID());
    location.setCity(cities.saveAndFlush(city));
    location.setHomeLocation(true);
    return locations.saveAndFlush(location).getId();
  }

  private static ShipRequestDto request(Ship of, ShipType wanted, String name) {
    return new ShipRequestDto(
        name,
        wanted.getId(),
        "LTI",
        null,
        false,
        of == null ? null : of.getVersion(),
        null,
        ShipOrigin.PLEDGE);
  }

  private LoadoutDto equipped(Ship of, String name) {
    LoadoutDto created = create(of, name);
    UUID owner = of.getOwner().getId();
    equipment.save(
        owner,
        created.id(),
        new LoadoutEquipmentRequest(
            0L, List.of(EquipmentFixtures.entry("hardpoint_shield", null)), null, List.of()));
    notes.create(owner, created.id(), new LoadoutNoteCreateRequest("hardpoint_shield", "Later"));
    activeLoadouts.change(owner, of.getId(), new ActiveLoadoutRequest(created.id(), 0L));
    entityManager.flush();
    return created;
  }

  private LoadoutDto create(Ship of, String name) {
    LoadoutDto created =
        service.create(of.getOwner().getId(), of.getId(), new LoadoutCreateRequest(name, null));
    entityManager.flush();
    return created;
  }

  private void assertAnnounced(VerificationMode announcements) {
    verify(publisher, announcements)
        .publishAfterCommit(
            eq(LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, member.getId())), any());
  }
}
