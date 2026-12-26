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
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** Covers which loadout of a ship is active (REQ-LOADOUT-002, REQ-LOADOUT-015). */
@SpringBootTest
@Transactional
class ActiveLoadoutServiceTest {

  private static final String TAG = "Active" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private ActiveLoadoutService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private ShipRepository ships;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private LoadoutFixtures fixtures;
  private HangarFixtures hangar;
  private User member;
  private ShipType type;
  private UUID shipId;
  private LoadoutDto escort;
  private LoadoutDto racing;

  @BeforeEach
  void seed() {
    fixtures = LoadoutFixtures.of(context);
    hangar = HangarFixtures.of(context).withTag(TAG);
    member = hangar.user("member");
    type = fixtures.withPorts(hangar.shipType("Gladius", true));
    shipId = hangar.ship(member, type).getId();
    escort = create(shipId, "Escort");
    racing = create(shipId, "Racing");
  }

  @Test
  void aNewLoadout_isNotActive() {
    assertThat(service.of(shipId)).isEqualTo(new ActiveLoadoutDto(null, null, 0));
    assertThat(loadouts.view(member.getId(), shipId).active()).isEqualTo(service.of(shipId));
  }

  @Test
  void markingASecondLoadout_takesTheMarkFromTheFirst_andClearingLeavesNone() {
    Instant before = Instant.now();

    ActiveLoadoutDto first = mark(escort.id(), 0);
    ActiveLoadoutDto second = mark(racing.id(), first.activeVersion());

    assertThat(first.loadoutId()).isEqualTo(escort.id());
    assertThat(first.markedAt()).isBetween(before, Instant.now());
    assertThat(second.loadoutId()).isEqualTo(racing.id());
    assertThat(loadouts.view(member.getId(), shipId).active().loadoutId()).isEqualTo(racing.id());

    ActiveLoadoutDto none = mark(null, second.activeVersion());

    assertThat(none.loadoutId()).isNull();
    assertThat(none.markedAt()).isNull();
    assertThat(none.activeVersion()).isEqualTo(second.activeVersion() + 1);
  }

  @Test
  void creatingCopyingAndEditing_leaveTheMark() {
    ActiveLoadoutDto marked = mark(escort.id(), 0);

    create(shipId, "Third");
    loadouts
        .copy(member.getId(), escort.id(), new LoadoutCopyRequest("Escort 2"), NotesAccess.GRANTED)
        .loadout();
    loadouts.changeLabel(member.getId(), escort.id(), new LoadoutLabelRequest("Renamed", null, 0L));

    assertThat(service.of(shipId)).isEqualTo(marked);
  }

  @Test
  void theMarkAndTheFittedFlag_neverChangeEachOther() {
    jdbc.update("UPDATE ship SET fitted = true WHERE id = ?", shipId);
    entityManager.clear();

    ActiveLoadoutDto marked = mark(escort.id(), 0);

    assertThat(fitted()).as("after marking").isTrue();
    ships.resetAllFittedScoped(true, null, Set.of(), Set.of(), null);
    assertThat(fitted()).as("after the reset").isFalse();
    assertThat(service.of(shipId)).as("after the reset").isEqualTo(marked);
    mark(null, marked.activeVersion());
    assertThat(fitted()).as("after clearing").isFalse();
  }

  @Test
  void aMark_conflictsWithNoOtherPart_andRefusesAStaleCounter() {
    Long shipVersion = shipVersion();

    mark(escort.id(), 0);
    loadouts.changeLabel(member.getId(), escort.id(), new LoadoutLabelRequest("Renamed", null, 0L));

    assertThat(shipVersion()).as("the ship's own version").isEqualTo(shipVersion);
    assertThatThrownBy(() -> mark(racing.id(), 0))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(service.of(shipId).loadoutId()).isEqualTo(escort.id());
  }

  @Test
  void markingTheActiveLoadoutAgain_keepsItsTimeAndRecordsNothing() {
    ActiveLoadoutDto marked = mark(escort.id(), 0);
    entityManager.flush();
    int recorded = fixtures.audits(member.getId()).size();

    assertThat(mark(escort.id(), marked.activeVersion())).isEqualTo(marked);

    entityManager.flush();
    assertThat(fixtures.audits(member.getId())).hasSize(recorded);
  }

  @Test
  void deletingTheActiveLoadout_leavesNoneActive_andRaisesTheCounter() {
    ActiveLoadoutDto marked = mark(escort.id(), 0);

    loadouts.delete(member.getId(), racing.id(), null);
    assertThat(service.of(shipId)).as("another one deleted").isEqualTo(marked);
    loadouts.delete(member.getId(), escort.id(), null);

    assertThat(service.of(shipId))
        .isEqualTo(new ActiveLoadoutDto(null, null, marked.activeVersion() + 1));
  }

  @Test
  void aShipWhoseLoadoutsAreDormant_refusesAMark() {
    fixtures.dropPorts(type);

    assertThatThrownBy(() -> mark(escort.id(), 0))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal ->
                assertThat(refusal.getProblemCode())
                    .isEqualTo(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE));
  }

  @Test
  void anotherMembersShip_andALoadoutOfAnotherShip_readAsMissing() {
    User stranger = hangar.user("stranger");
    Ship second = hangar.ship(member, type);
    LoadoutDto elsewhere = create(second.getId(), "Elsewhere");

    assertThatThrownBy(() ->
            service.change(stranger.getId(), shipId, new ActiveLoadoutRequest(escort.id(), 0L)))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> mark(elsewhere.id(), 0)).isInstanceOf(NotFoundException.class);
  }

  @Test
  void theDatabase_refusesAMarkOnALoadoutOfAnotherShip() {
    Ship second = hangar.ship(member, type);
    entityManager.flush();

    assertThatThrownBy(() ->
            jdbc.update(
                "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at)"
                    + " VALUES (?, ?, now())",
                second.getId(),
                escort.id()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("fk_ship_active_loadout_loadout");
  }

  @Test
  void eachChangeOfTheMark_recordsOneEvent() {
    ActiveLoadoutDto marked = mark(escort.id(), 0);
    mark(null, marked.activeVersion());
    entityManager.flush();

    assertThat(fixtures.audits(member.getId()))
        .filteredOn(row -> "LOADOUT_ACTIVE_CHANGED".equals(row.get("event_type")))
        .extracting(
            row -> row.get("subject_id"),
            row -> row.get("subject_label"),
            row -> row.get("details"))
        .containsExactly(
            tuple(escort.id(), type.getName(), "state=SET"),
            tuple(escort.id(), type.getName(), "state=CLEARED"));
  }

  private LoadoutDto create(UUID ship, String name) {
    return loadouts.create(member.getId(), ship, new LoadoutCreateRequest(name, null));
  }

  private ActiveLoadoutDto mark(UUID loadoutId, long seen) {
    return service.change(member.getId(), shipId, new ActiveLoadoutRequest(loadoutId, seen));
  }

  private Boolean fitted() {
    return jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, shipId);
  }

  private Long shipVersion() {
    return jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, shipId);
  }
}
