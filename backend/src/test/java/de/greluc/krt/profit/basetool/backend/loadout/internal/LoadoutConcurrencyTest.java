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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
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

/**
 * Races committed writes of one ship's loadouts: the limit and the unique name hold, and a loser is
 * refused by its rule, never by an error (REQ-LOADOUT-001).
 */
@SpringBootTest
class LoadoutConcurrencyTest {

  private static final int WRITERS = 6;
  private static final int TIMEOUT_SECONDS = 30;

  @Autowired private LoadoutService service;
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

    List<Optional<LoadoutProblemCode>> outcomes = race(writer -> "Racer " + writer);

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
        race(writer -> writer % 2 == 0 ? "Escort" : "ESCORT");

    assertThat(outcomes).filteredOn(Optional::isEmpty).hasSize(1);
    assertThat(outcomes)
        .filteredOn(Optional::isPresent)
        .containsOnly(Optional.of(LoadoutProblemCode.LOADOUT_NAME_TAKEN));
    assertThat(service.view(member.getId(), ship.getId()).loadouts()).hasSize(1);
  }

  private List<Optional<LoadoutProblemCode>> race(IntFunction<String> nameOfWriter)
      throws Exception {
    CyclicBarrier start = new CyclicBarrier(WRITERS);
    try (ExecutorService pool = Executors.newFixedThreadPool(WRITERS)) {
      List<Future<Optional<LoadoutProblemCode>>> writes =
          IntStream.range(0, WRITERS)
              .mapToObj(writer ->
                  pool.submit(() -> {
                    start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return outcome(nameOfWriter.apply(writer));
                  }))
              .toList();
      List<Optional<LoadoutProblemCode>> outcomes = new ArrayList<>();
      for (Future<Optional<LoadoutProblemCode>> write : writes) {
        outcomes.add(write.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      }
      return outcomes;
    }
  }

  private Optional<LoadoutProblemCode> outcome(String name) {
    try {
      create(name);
      return Optional.empty();
    } catch (LoadoutRefusedException refusal) {
      return Optional.of(refusal.getProblemCode());
    }
  }

  private void create(String name) {
    service.create(member.getId(), ship.getId(), new LoadoutCreateRequest(name, null));
  }
}
