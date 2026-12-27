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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Races committed writes of one ship's loadouts: the limit, the unique name and the single active
 * mark hold, and a loser is refused by its rule, never by an error (REQ-LOADOUT-001,
 * REQ-LOADOUT-002).
 */
@SpringBootTest
class LoadoutConcurrencyTest {

  private static final int WRITERS = 6;
  private static final int TIMEOUT_SECONDS = 30;

  @Autowired private LoadoutService service;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private ApplicationContext context;

  /** Removes the member and the ship type with the ship and its loadouts. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private User member;
  private Ship ship;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("LoadoutRace").withCommitted(committed);
    member = hangar.user("member");
    ShipType type =
        LoadoutFixtures.of(context).withPorts(hangar.shipType("Hull " + UUID.randomUUID(), true));
    ship = hangar.ship(member, type);
  }

  @Test
  void racingCreations_neverStoreAnEleventhLoadout() throws Exception {
    int free = 2;
    LoadoutFixtures.names(LoadoutService.MAX_PER_SHIP - free).forEach(this::create);

    List<Optional<LoadoutProblemCode>> outcomes = race(writer -> refusal("Racer " + writer));

    assertThat(outcomes)
        .filteredOn(Optional::isEmpty)
        .as("the creations that found a free place")
        .hasSize(free);
    assertThat(outcomes)
        .filteredOn(Optional::isPresent)
        .containsOnly(Optional.of(LoadoutProblemCode.LOADOUT_LIMIT_REACHED));
    assertThat(service.view(member.getId(), ship.getId()).loadouts())
        .hasSize(LoadoutService.MAX_PER_SHIP);
  }

  @Test
  void racingCreationsOfOneName_storeItOnce() throws Exception {
    List<Optional<LoadoutProblemCode>> outcomes =
        race(writer -> refusal(writer % 2 == 0 ? "Escort" : "ESCORT"));

    assertThat(outcomes).filteredOn(Optional::isEmpty).hasSize(1);
    assertThat(outcomes)
        .filteredOn(Optional::isPresent)
        .containsOnly(Optional.of(LoadoutProblemCode.LOADOUT_NAME_TAKEN));
    assertThat(service.view(member.getId(), ship.getId()).loadouts()).hasSize(1);
  }

  @Test
  void racingMarks_leaveOneLoadoutActive_andRefuseTheOthersAsStale() throws Exception {
    LoadoutFixtures.names(WRITERS).forEach(this::create);
    List<UUID> stored =
        service.view(member.getId(), ship.getId()).loadouts().stream().map(LoadoutDto::id).toList();

    List<Boolean> won = race(writer -> marks(stored.get(writer)));

    assertThat(won).filteredOn(Boolean::booleanValue).hasSize(1);
    ActiveLoadoutDto active = activeLoadouts.of(ship.getId());
    assertThat(active.loadoutId()).isEqualTo(stored.get(won.indexOf(true)));
    assertThat(active.activeVersion()).isEqualTo(1);
  }

  @Test
  void racingSavesOfTheSlots_storeOne_andRefuseTheOthersAsStale() throws Exception {
    UUID loadout =
        commands
            .create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null))
            .id();

    List<Boolean> won = race(writer -> empties(loadout, 0L));

    assertThat(won).filteredOn(Boolean::booleanValue).hasSize(1);
    LoadoutEquipmentDto stored = equipment.view(member.getId(), loadout);
    assertThat(stored.equipmentVersion()).isEqualTo(1);
    assertThat(stored.entries()).hasSize(1);
  }

  @Test
  void racingNotesOnOneSlot_storeOne_andRefuseTheOthersAsStale() throws Exception {
    UUID loadout =
        commands
            .create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null))
            .id();

    List<Boolean> won = race(writer -> writesNote(loadout, writer));

    assertThat(won).filteredOn(Boolean::booleanValue).hasSize(1);
    assertThat(notes.view(member.getId(), loadout).notes())
        .extracting(LoadoutNoteDto::text)
        .containsExactly("Notiz " + won.indexOf(true));
  }

  @Test
  void movesRacingWithASave_storeOne_andRefuseTheOthersAsStale() throws Exception {
    LoadoutFixtures.of(context).withPort(ship.getShipType(), "hardpoint_shield_aft");
    UUID loadout =
        commands
            .create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null))
            .id();
    empties(loadout, 0L);

    List<Boolean> won = race(writer -> writer == 0 ? resets(loadout) : movesAft(loadout));

    assertThat(won).filteredOn(Boolean::booleanValue).hasSize(1);
    LoadoutEquipmentDto stored = equipment.view(member.getId(), loadout);
    assertThat(stored.equipmentVersion()).isEqualTo(2);
    assertThat(stored.entries()).hasSize(won.getFirst() ? 0 : 1);
  }

  private boolean resets(UUID loadoutId) {
    try {
      commands.saveEquipment(
          member.getId(), loadoutId, new LoadoutEquipmentRequest(1L, List.of(), null, List.of()));
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private boolean movesAft(UUID loadoutId) {
    try {
      commands.moveEntry(
          member.getId(),
          loadoutId,
          new LoadoutMoveRequest(1L, "hardpoint_shield", "hardpoint_shield_aft", false),
          NotesAccess.GRANTED);
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private boolean writesNote(UUID loadoutId, int writer) {
    try {
      notes.create(
          member.getId(),
          loadoutId,
          new LoadoutNoteCreateRequest("hardpoint_shield", "Notiz " + writer));
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private boolean empties(UUID loadoutId, long version) {
    try {
      commands.saveEquipment(
          member.getId(),
          loadoutId,
          new LoadoutEquipmentRequest(
              version,
              List.of(EquipmentFixtures.entry("hardpoint_shield", null)),
              null,
              List.of()));
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private static <T> List<T> race(IntFunction<T> write) throws Exception {
    CyclicBarrier start = new CyclicBarrier(WRITERS);
    try (ExecutorService pool = Executors.newFixedThreadPool(WRITERS)) {
      List<Future<T>> writes =
          IntStream.range(0, WRITERS)
              .mapToObj(writer ->
                  pool.submit(() -> {
                    start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return write.apply(writer);
                  }))
              .toList();
      List<T> outcomes = new ArrayList<>();
      for (Future<T> result : writes) {
        outcomes.add(result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      }
      return outcomes;
    }
  }

  private boolean marks(UUID loadoutId) {
    try {
      commands.changeActive(member.getId(), ship.getId(), new ActiveLoadoutRequest(loadoutId, 0L));
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private Optional<LoadoutProblemCode> refusal(String name) {
    try {
      create(name);
      return Optional.empty();
    } catch (LoadoutRefusedException refusal) {
      return Optional.of(refusal.getProblemCode());
    }
  }

  private void create(String name) {
    commands.create(member.getId(), ship.getId(), new LoadoutCreateRequest(name, null));
  }
}
