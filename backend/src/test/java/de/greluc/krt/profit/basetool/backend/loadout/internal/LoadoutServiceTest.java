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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers creating, copying, relabelling, listing and deleting the loadouts of a hangar ship
 * (REQ-LOADOUT-001, REQ-LOADOUT-012, REQ-LOADOUT-014, REQ-LOADOUT-015, REQ-LOADOUT-045).
 */
@SpringBootTest
@Transactional
class LoadoutServiceTest {

  private static final String TAG = "Loadout" + UUID.randomUUID().toString().substring(0, 8);
  private static final String LINK = "https://www.erkul.games/loadout/ZzzCodeZzz";

  @Autowired private LoadoutService service;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private HangarService hangarService;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private LoadoutFixtures fixtures;
  private HangarFixtures hangar;
  private User member;
  private User other;
  private ShipType type;
  private Ship ship;

  @BeforeEach
  void seed() {
    fixtures = LoadoutFixtures.of(context);
    hangar = HangarFixtures.of(context).withTag(TAG);
    member = hangar.user("member");
    other = hangar.user("other");
    type = fixtures.withPorts(hangar.shipType("Gladius", true));
    ship = hangar.ship(member, type);
  }

  @Test
  void create_storesALoadout_whichTheMembersViewLists() {
    LoadoutDto created = create("  Escort ", LINK);

    ShipLoadoutsDto view = service.view(member.getId(), ship.getId());
    assertThat(view.carriesLoadouts()).isTrue();
    assertThat(view.loadouts()).containsExactly(created);
    assertThat(created.name()).isEqualTo("Escort");
    assertThat(created.erkulUrl()).isEqualTo(LINK);
    assertThat(created.labelVersion()).isZero();
  }

  @Test
  void theEleventhLoadoutOfAShip_isRefused_andADeletedOneMakesRoom() {
    LoadoutDto first = create("Fit 0", null);
    LoadoutFixtures.names(9).forEach(name -> create(name, null));

    refused(LoadoutProblemCode.LOADOUT_LIMIT_REACHED, () -> create("One too many", null));
    refused(LoadoutProblemCode.LOADOUT_LIMIT_REACHED, () -> copy(first, "Copy too many"));
    service.delete(member.getId(), first.id(), null);

    assertThat(create("Fits again", null).name()).isEqualTo("Fits again");
  }

  @Test
  void theDatabase_refusesAnEleventhPlaceAndAPlaceTakenTwice() {
    insertAt(1, "One");

    assertThatThrownBy(() -> insertAt(1, "Two"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("uq_ship_loadout_place");
  }

  @Test
  void theDatabase_refusesAPlaceAboveTen() {
    assertThatThrownBy(() -> insertAt(LoadoutService.MAX_PER_SHIP + 1, "Eleven"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_ship_loadout_place");
  }

  @Test
  void aNameThatDiffersOnlyInCase_isRefusedOnTheSameShip_andFreeOnAnotherOne() {
    LoadoutDto escort = create("Escort", null);
    LoadoutDto racing = create("Racing", null);

    refused(LoadoutProblemCode.LOADOUT_NAME_TAKEN, () -> create("ESCORT", null));
    refused(LoadoutProblemCode.LOADOUT_NAME_TAKEN, () -> copy(escort, "escort"));
    refused(LoadoutProblemCode.LOADOUT_NAME_TAKEN, () -> relabel(racing, "eScort", null));

    assertThat(relabel(escort, "ESCORT", null).name()).as("its own name").isEqualTo("ESCORT");
    Ship second = hangar.ship(member, type);
    assertThat(
            service
                .create(member.getId(), second.getId(), new LoadoutCreateRequest("Escort", null))
                .name())
        .isEqualTo("Escort");
  }

  @Test
  void copy_takesTheErkulLinkAlong_underItsOwnName() {
    LoadoutDto source = create("Escort", LINK);

    LoadoutDto copy = copy(source, "Escort 2");

    assertThat(copy.id()).isNotEqualTo(source.id());
    assertThat(copy.name()).isEqualTo("Escort 2");
    assertThat(copy.erkulUrl()).isEqualTo(LINK);
    assertThat(service.view(member.getId(), ship.getId()).loadouts())
        .extracting(LoadoutDto::name)
        .containsExactly("Escort", "Escort 2");
  }

  @Test
  void changeLabel_raisesOnlyItsOwnCounter_andRefusesAStaleOne() {
    LoadoutDto created = create("Escort", null);
    Long shipVersion = ship.getVersion();

    LoadoutDto changed = relabel(created, "Racing", LINK);

    assertThat(changed.labelVersion()).isEqualTo(created.labelVersion() + 1);
    assertThat(changed.name()).isEqualTo("Racing");
    assertThat(changed.erkulUrl()).isEqualTo(LINK);
    assertThatThrownBy(() -> relabel(created, "Stale", null))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(
            jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, ship.getId()))
        .as("the ship's own version")
        .isEqualTo(shipVersion);
    assertThat(relabel(changed, "Racing", "  ").erkulUrl()).as("a blank link").isNull();
  }

  @Test
  void aLabelThatStaysTheSame_writesAndRecordsNothing() {
    LoadoutDto created = create("Escort", LINK);

    assertThat(relabel(created, "Escort", LINK)).isEqualTo(created);

    assertThat(eventTypes()).containsExactly("LOADOUT_CREATED");
  }

  @Test
  void aLoaner_carriesLoadouts() {
    Ship loaner =
        hangar.ship(
            member,
            type,
            row -> {
              row.setOrigin(ShipOrigin.LOANER);
              row.setInsurance(null);
              row.setName(null);
            });

    assertThat(
            service
                .create(member.getId(), loaner.getId(), new LoadoutCreateRequest("Escort", null))
                .name())
        .isEqualTo("Escort");
  }

  @Test
  void aConceptShipWithATree_andATypeWithoutOne_carryNoLoadouts() {
    ShipType concept = fixtures.withPorts(hangar.shipType("Concept", true));
    Ship planned = hangar.ship(member, hangar.markConcept(concept));
    Ship treeless = hangar.ship(member, hangar.shipType("Treeless", true));

    for (Ship refusedShip : List.of(planned, treeless)) {
      refused(
          LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE,
          () ->
              service.create(
                  member.getId(), refusedShip.getId(), new LoadoutCreateRequest("Escort", null)));
      assertThat(service.view(member.getId(), refusedShip.getId()).carriesLoadouts()).isFalse();
    }
  }

  @Test
  void aDormantLoadout_canOnlyBeReadAndDeleted() {
    LoadoutDto loadout = create("Escort", null);
    fixtures.dropPorts(type);

    ShipLoadoutsDto view = service.view(member.getId(), ship.getId());
    assertThat(view.carriesLoadouts()).isFalse();
    assertThat(view.loadouts()).containsExactly(loadout);
    refused(
        LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE, () -> relabel(loadout, "Racing", null));
    refused(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE, () -> copy(loadout, "Copy"));
    refused(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE, () -> create("New", null));

    service.delete(member.getId(), loadout.id(), null);

    assertThat(service.view(member.getId(), ship.getId()).loadouts()).isEmpty();
  }

  @Test
  void anEditOfTheShipsLocation_andWritesOfItsLoadouts_neverConflict() {
    long seenBeforeTheLoadout = version(ship);

    LoadoutDto loadout = create("Escort", null);
    long seenBeforeTheRename = moveSomewhere(seenBeforeTheLoadout);
    LoadoutDto renamed = relabel(loadout, "Racing", null);
    moveSomewhere(seenBeforeTheRename);

    assertThat(renamed.name()).isEqualTo("Racing");
    assertThat(seenBeforeTheRename)
        .as("the edit itself counts")
        .isGreaterThan(seenBeforeTheLoadout);
  }

  @Test
  void aRename_andWritesOfTheSlotsANoteAndTheMark_neverConflict() {
    LoadoutDto seen = create("Escort", null);
    UUID owner = member.getId();

    equipment.save(
        owner,
        seen.id(),
        new LoadoutEquipmentRequest(
            0L, List.of(EquipmentFixtures.entry("hardpoint_shield", null)), null, List.of()));
    LoadoutNoteDto note =
        notes.create(owner, seen.id(), new LoadoutNoteCreateRequest("hardpoint_shield", "Note"));
    activeLoadouts.change(owner, ship.getId(), new ActiveLoadoutRequest(seen.id(), 0L));
    LoadoutDto renamed = relabel(seen, "Racing", null);

    assertThat(renamed.name()).isEqualTo("Racing");
    assertThat(
            equipment
                .save(owner, seen.id(), new LoadoutEquipmentRequest(1L, List.of(), null, List.of()))
                .equipmentVersion())
        .isEqualTo(2);
    notes.delete(owner, seen.id(), note.id(), note.version());
    assertThat(
            activeLoadouts
                .change(owner, ship.getId(), new ActiveLoadoutRequest(null, 1L))
                .activeVersion())
        .isEqualTo(2);
  }

  @Test
  void anotherMembersShipAndLoadout_readAsMissing() {
    LoadoutDto loadout = create("Escort", null);
    UUID stranger = other.getId();

    List<Consumer<LoadoutService>> calls =
        List.of(
            loadouts -> loadouts.view(stranger, ship.getId()),
            loadouts ->
                loadouts.create(stranger, ship.getId(), new LoadoutCreateRequest("X", null)),
            loadouts ->
                loadouts
                    .copy(stranger, loadout.id(), new LoadoutCopyRequest("X"), NotesAccess.GRANTED)
                    .loadout(),
            loadouts ->
                loadouts.changeLabel(
                    stranger, loadout.id(), new LoadoutLabelRequest("X", null, 0L)),
            loadouts -> loadouts.delete(stranger, loadout.id(), null));

    assertThat(calls)
        .allSatisfy(call ->
            assertThatThrownBy(() -> call.accept(service)).isInstanceOf(NotFoundException.class));
    assertThat(service.view(member.getId(), ship.getId()).loadouts()).containsExactly(loadout);
  }

  @Test
  void everyWrite_recordsOneEvent_whichNamesNeitherNameNorLink() {
    LoadoutDto loadout = create("ZzzNameZzz", LINK);
    LoadoutDto copy = copy(loadout, "ZzzOtherZzz");
    relabel(loadout, "ZzzRenamedZzz", LINK);
    service.delete(member.getId(), copy.id(), null);

    List<Map<String, Object>> rows = audits();
    assertThat(rows)
        .extracting(row -> row.get("event_type"), row -> row.get("details"))
        .containsExactly(
            tuple("LOADOUT_CREATED", "origin=CREATED entries=0"),
            tuple("LOADOUT_CREATED", "origin=COPIED entries=0"),
            tuple("LOADOUT_LABEL_CHANGED", "nameChanged=true erkulLinkChanged=false"),
            tuple("LOADOUT_DELETED", "entries=0 shared=false missionChoices=0"));
    assertThat(rows)
        .allSatisfy(row -> {
          assertThat(row.get("subject_label")).isEqualTo(type.getName());
          assertThat(row.toString()).doesNotContain("Zzz");
        });
  }

  @Test
  void deletingTheShip_takesItsLoadoutsAlong_withoutAnEventPerLoadout() {
    create("Escort", null);
    create("Racing", null);
    int before = audits().size();

    jdbc.update("DELETE FROM ship WHERE id = ?", ship.getId());

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM ship_loadout WHERE ship_id = ?", Long.class, ship.getId()))
        .isZero();
    assertThat(audits()).hasSize(before);
  }

  /** Edits the ship's location behind the version the caller last saw and returns the new one. */
  private long moveSomewhere(long version) {
    UUID location = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, location, "Place " + location);
    Ship moved =
        hangarService
            .updateShip(
                member.getId(),
                ship.getId(),
                new ShipRequestDto(
                    null, type.getId(), "LTI", location, false, version, null, ShipOrigin.PLEDGE))
            .ship();
    entityManager.flush();
    return version(moved);
  }

  private static long version(Ship ship) {
    return Objects.requireNonNull(ship.getVersion());
  }

  private LoadoutDto create(String name, String link) {
    return service.create(member.getId(), ship.getId(), new LoadoutCreateRequest(name, link));
  }

  private LoadoutDto copy(LoadoutDto source, String name) {
    return service
        .copy(member.getId(), source.id(), new LoadoutCopyRequest(name), NotesAccess.GRANTED)
        .loadout();
  }

  private LoadoutDto relabel(LoadoutDto seen, String name, String link) {
    return service.changeLabel(
        member.getId(), seen.id(), new LoadoutLabelRequest(name, link, seen.labelVersion()));
  }

  private void insertAt(int place, String name) {
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        ship.getId(),
        place,
        name);
  }

  private List<Map<String, Object>> audits() {
    entityManager.flush();
    return fixtures.audits(member.getId());
  }

  private List<Object> eventTypes() {
    return audits().stream().map(row -> row.get("event_type")).toList();
  }

  private static void refused(LoadoutProblemCode code, Runnable write) {
    assertThatThrownBy(write::run)
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> assertThat(refusal.getProblemCode()).isEqualTo(code));
  }

  @Test
  void aShipsList_namesTheShipAndItsType() {
    ship.setName("Ada");

    ShipLoadoutsDto view = service.view(member.getId(), ship.getId());

    assertThat(view.shipName()).isEqualTo("Ada");
    assertThat(view.shipTypeName()).isEqualTo(ship.getShipType().getName());
  }
}
