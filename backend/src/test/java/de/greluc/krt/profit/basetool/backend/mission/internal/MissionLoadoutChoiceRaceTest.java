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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionLoadoutReader;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionShipLoadout;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Plays a choice for a mission against the deletion of the chosen loadout, another ship on the
 * unit, the deletion of the ship and the deletion or merge of the owner's account, and the merge
 * also against an assignment by the owner, all committed.
 */
@SpringBootTest
class MissionLoadoutChoiceRaceTest {

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MissionRepository missions;
  @Autowired private MissionLoadoutChoiceService choices;
  @Autowired private MissionStructureService structure;
  @Autowired private MissionLoadoutReader reader;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private HangarService hangarService;
  @Autowired private UserDeletionService accountDeletion;
  @Autowired private UserAccountMergeService accountMerge;
  @Autowired private RoleRepository roles;

  /** Removes the member, the ship type and the mission. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;
  private User member;
  private ShipType type;
  private UUID owner;
  private UUID manager;
  private UUID survivor;
  private UUID loadout;
  private UUID chosenShip;
  private UUID otherShip;
  private UUID missionId;
  private UUID unitId;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context)
            .withTag("ChoiceRace" + UUID.randomUUID())
            .withCommitted(committed);
    type = hangar.shipType("Gladius", true);
    jdbc.update(
        "INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, types, flags,"
            + " port_tags, required_tags)"
            + " VALUES (?, ?, 0, 'hardpoint_shield', '{Shield}', '{}', '{}', '{}')",
        UUID.randomUUID(),
        type.getId());
    member = hangar.user("owner", user -> user.setInKeycloak(false));
    owner = member.getId();
    manager =
        hangar
            .user("manager", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
    survivor = hangar.user("survivor").getId();
    Ship ship = hangar.ship(member, type);
    chosenShip = ship.getId();
    otherShip = hangar.ship(member, type).getId();
    loadout = loadouts.create(owner, ship.getId(), new LoadoutCreateRequest("Escort", null)).id();
    Mission mission = new Mission();
    mission.setName("Choice race");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    MissionUnit unit = new MissionUnit();
    unit.setName("Alpha");
    unit.setShip(ship);
    mission.addAssignedUnit(unit);
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(member);
    mission.addParticipant(participant);
    Mission stored = missions.saveAndFlush(mission);
    missionId = committed.mission(stored.getId());
    unitId = stored.getAssignedUnits().iterator().next().getId();
  }

  @AfterEach
  void closeRace() {
    race.close();
    jdbc.update("DELETE FROM erased_account WHERE id = ?", owner);
  }

  @Test
  void aChoiceWaitsForTheDeletion_andFindsNoLoadout() throws Exception {
    LockRace.Held<Void> deletion = race.hold(null, this::delete);
    Future<MissionUnitLoadoutDto> choice = race.startWaiting(member(), this::choose);
    deletion.commit();

    assertThatThrownBy(() -> LockRace.finish(choice)).hasCauseInstanceOf(NotFoundException.class);
    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
  }

  @Test
  void aDeletionWaitsForTheChoice_andTakesItBack() throws Exception {
    LockRace.Held<MissionUnitLoadoutDto> choice = race.hold(member(), this::choose);
    Future<Void> deletion = race.startWaiting(null, this::delete);
    choice.commit();
    LockRace.finish(deletion);

    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
    assertThat(choiceVersions()).containsExactly(2L);
  }

  @Test
  void aChoiceWaitsForAnotherShip_andFindsNoUnit() throws Exception {
    LockRace.Held<Void> assignment = race.hold(manager(), this::assignOtherShip);
    Future<MissionUnitLoadoutDto> choice = race.startWaiting(member(), this::choose);
    assignment.commit();

    assertThatThrownBy(() -> LockRace.finish(choice)).hasCauseInstanceOf(NotFoundException.class);
    assertThat(choiceVersions()).isEmpty();
  }

  @Test
  void anotherShipWaitsForTheChoice_andEndsIt() throws Exception {
    LockRace.Held<MissionUnitLoadoutDto> choice = race.hold(member(), this::choose);
    Future<Void> assignment = race.startWaiting(manager(), this::assignOtherShip);
    choice.commit();
    LockRace.finish(assignment);

    assertThat(choiceVersions()).containsExactly(2L);
    assertThat(
            jdbc.queryForList(
                "SELECT loadout_id FROM mission_unit_loadout_choice WHERE mission_unit_id = ?",
                UUID.class,
                unitId))
        .containsOnlyNulls();
  }

  @Test
  void aChoiceAndTheDeletionOfItsShip_doNotDeadlock() throws Exception {
    race.whileShipIsAwaited(
        chosenShip,
        member(),
        this::choose,
        member(),
        () -> hangarService.deleteShip(owner, chosenShip));

    assertThat(ships(owner)).containsExactly(otherShip);
    assertThat(choiceVersions()).containsExactly(2L);
  }

  @Test
  void aChoiceAndTheDeletionOfItsOwner_doNotDeadlock() throws Exception {
    race.whileShipIsAwaited(chosenShip, member(), this::choose, manager(), this::deleteOwner);

    assertThat(ships(owner)).isEmpty();
  }

  @Test
  void aChoiceAndTheMergeOfItsOwner_doNotDeadlock() throws Exception {
    race.whileShipIsAwaited(chosenShip, member(), this::choose, manager(), this::mergeOwner);

    assertThat(ships(survivor)).containsExactlyInAnyOrder(chosenShip, otherShip);
    assertThat(choiceVersions()).containsExactly(1L);
  }

  @Test
  void anAssignmentOfALoanerAndTheDeletionOfTheShipItEndsWith_doNotDeadlock() throws Exception {
    UUID loaner = hangar.ship(member, type, HangarFixtures.LOANER).getId();
    race.whileShipIsAwaited(
        loaner,
        manager(),
        () -> assign(loaner, null),
        member(),
        () -> hangarService.deleteShip(owner, chosenShip));

    assertThat(ships(owner)).containsExactly(otherShip);
    assertThat(shipOfTheUnit()).isNull();
  }

  @Test
  void anAssignmentOfALoanerAndTheDeletionOfAnotherShipThatRewritesIt_doNotDeadlock()
      throws Exception {
    ShipType granting = hangar.shipType("Kraken", false);
    ShipType loanerType = hangar.shipType("Polaris", true);
    hangar.ship(member, granting);
    UUID loaner = hangar.ship(member, loanerType, HangarFixtures.LOANER).getId();
    HangarFixtures.grantLoaner(jdbc, granting.getId(), loanerType.getId());

    race.whileShipIsAwaited(
        loaner,
        manager(),
        () -> assign(loaner, null),
        member(),
        () -> hangarService.deleteShip(owner, chosenShip));

    assertThat(ships(owner)).contains(loaner, otherShip).doesNotContain(chosenShip);
    assertThat(shipOfTheUnit()).isEqualTo(loaner);
  }

  @Test
  void anAssignmentByTheOwnerAndTheMergeOfTheirAccount_doNotDeadlock() throws Exception {
    race.whileShipIsAwaited(
        otherShip,
        LockRace.Caller.of(owner, Roles.ADMIN),
        () -> assign(otherShip, owner),
        manager(),
        this::mergeOwner);

    assertThat(ships(survivor)).containsExactlyInAnyOrder(chosenShip, otherShip);
    assertThat(shipOfTheUnit()).isEqualTo(otherShip);
  }

  private Void deleteOwner() {
    accountDeletion.deleteUser(
        owner, UserDeletionService.KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
    return null;
  }

  private Void mergeOwner() {
    accountMerge.merge(owner, survivor, manager);
    return null;
  }

  private List<UUID> ships(UUID member) {
    return jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ?", UUID.class, member);
  }

  private LockRace.Caller member() {
    return LockRace.Caller.of(owner, Roles.KRT_MEMBER);
  }

  private MissionUnitLoadoutDto choose() {
    return choices.choose(owner, missionId, unitId, new MissionUnitLoadoutRequest(loadout, 0L));
  }

  private LockRace.Caller manager() {
    return LockRace.Caller.of(manager, Roles.ADMIN);
  }

  private Void assignOtherShip() {
    return assign(otherShip, null);
  }

  private Void assign(UUID ship, @Nullable UUID responsible) {
    structure.updateMissionUnit(
        missionId, unitId, null, "Alpha", null, ship, false, null, responsible, null);
    return null;
  }

  private @Nullable UUID shipOfTheUnit() {
    return jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unitId);
  }

  private List<Long> choiceVersions() {
    return jdbc.queryForList(
        "SELECT choice_version FROM mission_unit_loadout_choice WHERE mission_unit_id = ?",
        Long.class,
        unitId);
  }

  private Void delete() {
    loadouts.delete(owner, loadout);
    return null;
  }

  private LoadoutChoice flown() {
    assertThat(reader.of(missionId)).hasSize(1);
    MissionShipLoadout flown = reader.of(missionId).getFirst();
    return flown.choice();
  }
}
