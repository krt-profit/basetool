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

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.RANKED_OUTSIDE_KEYCLOAK;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers what an account merge and an account's deletion do to loadouts (REQ-LOADOUT-021,
 * REQ-LOADOUT-045).
 */
@SpringBootTest
@Transactional
class LoadoutAccountLifecycleTest {

  @Autowired private LoadoutService service;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutUserErasure erasure;
  @Autowired private UserAccountMergeService mergeService;
  @Autowired private LoadoutShareService sharing;
  @Autowired private SharingBans bans;
  @Autowired private ShipRepository ships;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;

  private LoadoutFixtures fixtures;
  private HangarFixtures hangar;
  private ShipType type;
  private User member;

  @BeforeEach
  void seed() {
    fixtures = LoadoutFixtures.of(context);
    hangar = HangarFixtures.of(context).withTag("LoadoutLife" + UUID.randomUUID());
    type = fixtures.withPorts(hangar.shipType("Gladius", true));
    member = hangar.user("member", RANKED_OUTSIDE_KEYCLOAK);
  }

  @Test
  void aMerge_movesTheLoadoutsAndTheActiveMarkWithTheirShips() {
    User target = hangar.user("target", RANKED_OUTSIDE_KEYCLOAK);
    User admin = hangar.user("admin", RANKED_OUTSIDE_KEYCLOAK);
    Ship ship = hangar.ship(member, type);
    LoadoutDto loadout = create(ship, "Escort");
    LoadoutEquipmentDto equipped = emptyShieldSlot(loadout);
    LoadoutNoteDto noted = note(loadout);
    ActiveLoadoutDto active =
        activeLoadouts.change(
            member.getId(), ship.getId(), new ActiveLoadoutRequest(loadout.id(), 0L));

    mergeService.merge(member.getId(), target.getId(), admin.getId());
    entityManager.flush();

    ShipLoadoutsDto moved = service.view(target.getId(), ship.getId());
    assertThat(moved.loadouts()).extracting(LoadoutDto::id).containsExactly(loadout.id());
    assertThat(equipment.view(target.getId(), loadout.id())).isEqualTo(equipped);
    assertThat(notes.view(target.getId(), loadout.id()).notes()).containsExactly(noted);
    assertThat(moved.active().loadoutId()).isEqualTo(active.loadoutId());
    assertThat(moved.active().activeVersion()).isEqualTo(active.activeVersion());
  }

  @Test
  void aMergeIntoABannedAccount_recordsEveryShareItEnds() {
    User target = hangar.user("target", RANKED_OUTSIDE_KEYCLOAK);
    User admin = hangar.user("admin", RANKED_OUTSIDE_KEYCLOAK);
    Ship ship = hangar.ship(member, type);
    LoadoutDto escort = create(ship, "Escort");
    LoadoutDto racing = create(ship, "Racing");
    sharing.share(member.getId(), escort.id());
    sharing.share(member.getId(), racing.id());
    bans.ban(target.getId());

    mergeService.merge(member.getId(), target.getId(), admin.getId());
    entityManager.flush();

    assertThat(service.view(target.getId(), ship.getId()).sharing().shares()).isEmpty();
    assertThat(fixtures.audits(target.getId()))
        .filteredOn(row -> "LOADOUT_SHARE_ENDED".equals(row.get("event_type")))
        .hasSize(2)
        .allSatisfy(row -> assertThat(row).containsEntry("details", "endedBy=BAN"));
  }

  @Test
  void anErasure_leavesNoLoadout_andRecordsOneSummary() {
    Ship ship = hangar.ship(member, type);
    LoadoutDto escort = create(ship, "Escort");
    emptyShieldSlot(escort);
    note(escort);
    entityManager.flush();
    jdbc.update(
        "INSERT INTO ship_loadout_weapon_assignment (id, loadout_id, slot_path, assignment)"
            + " VALUES (?, ?, 'nose', 'PILOT')",
        UUID.randomUUID(),
        escort.id());
    activeLoadouts.change(member.getId(), ship.getId(), new ActiveLoadoutRequest(escort.id(), 0L));
    create(hangar.ship(member, type), "Racing");
    entityManager.flush();
    int before = fixtures.audits(member.getId()).size();

    erasure.erase(member.getId(), UUID.randomUUID());
    ships.deleteByOwnerId(member.getId());
    entityManager.flush();

    for (String table : List.of("ship_loadout", "ship_active_loadout")) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM " + table + " WHERE ship_id = ?", Long.class, ship.getId()))
          .as(table)
          .isZero();
    }
    for (String table :
        List.of("ship_loadout_entry", "ship_loadout_weapon_assignment", "ship_loadout_note")) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM " + table + " WHERE loadout_id = ?",
                  Long.class,
                  escort.id()))
          .as(table)
          .isZero();
    }
    List<Map<String, Object>> rows = fixtures.audits(member.getId());
    assertThat(rows).hasSize(before + 1);
    assertThat(rows.getLast())
        .containsEntry("event_type", "LOADOUTS_PURGED_ON_USER_DELETION")
        .containsEntry("details", "loadouts=2 shares=0");
  }

  @Test
  void anErasureOfAMemberWithoutLoadouts_recordsNothing() {
    hangar.ship(member, type);

    erasure.erase(member.getId(), UUID.randomUUID());
    entityManager.flush();

    assertThat(fixtures.audits(member.getId())).isEmpty();
  }

  private LoadoutEquipmentDto emptyShieldSlot(LoadoutDto loadout) {
    return equipment.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(
            0L, List.of(EquipmentFixtures.entry("hardpoint_shield", null)), null, List.of()));
  }

  private LoadoutNoteDto note(LoadoutDto loadout) {
    return notes.create(
        member.getId(),
        loadout.id(),
        new LoadoutNoteCreateRequest("hardpoint_shield", "Aus einem Event"));
  }

  private LoadoutDto create(Ship ship, String name) {
    LoadoutDto created =
        service.create(ship.getOwner().getId(), ship.getId(), new LoadoutCreateRequest(name, null));
    entityManager.flush();
    return created;
  }
}
