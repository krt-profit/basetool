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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A change set at the limits of REQ-LXCH-006, 100 ops with 2,000 slot changes, alone and with as
 * many at once as the gateway admits large sets.
 */
@SpringBootTest
class ExchangeLoadoutLimitsTest {

  private static final int LOADOUTS_PER_SHIP = 10;
  private static final int OPS_PER_LOADOUT = 10;
  private static final int SLOTS_PER_OP = 20;
  private static final int SLOTS = 100;

  /** The large change sets the gateway relays at once. */
  private static final int IN_FLIGHT = 4;

  /** The gateway's read timeout on a relayed request. */
  private static final Duration RELAY_TIMEOUT = Duration.ofSeconds(30);

  /** The statements one op may take, however many slots it changes. */
  private static final int STATEMENTS_PER_OP = 40;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private HangarFixtures seed;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    seed = HangarFixtures.of(context).withTag("Ll" + UUID.randomUUID()).withCommitted(committed);
    stage = new ExchangeLoadoutStage(context, committed);
    stage.slots(IntStream.range(0, SLOTS).mapToObj(ExchangeLoadoutLimitsTest::slot).toList());
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void theLargestSet_takesStatementsPerOp_notPerSlot(@NotNull TestReporter reporter)
      throws Exception {
    UUID member = seed.member("limit-alone").getId();
    String ops = largest(member);

    long statements = StatementCounter.preparedBy(() -> run(member, ops));

    reporter.publishEntry("statements", Long.toString(statements));
    assertThat(statements)
        .isLessThan((long) LOADOUTS_PER_SHIP * OPS_PER_LOADOUT * STATEMENTS_PER_OP);
  }

  @Test
  void theLargestSets_finishWithinTheRelaysTimeout_withFourInFlight(@NotNull TestReporter reporter)
      throws Exception {
    List<UUID> members =
        IntStream.range(0, IN_FLIGHT)
            .mapToObj(number -> seed.member("limit-" + number).getId())
            .toList();
    List<String> sets = members.stream().map(this::largest).toList();
    List<Duration> took = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(IN_FLIGHT)) {
      List<Future<Duration>> running =
          IntStream.range(0, IN_FLIGHT)
              .mapToObj(number -> pool.submit(() -> run(members.get(number), sets.get(number))))
              .toList();
      for (Future<Duration> set : running) {
        took.add(set.get());
      }
    }

    reporter.publishEntry("took", took.toString());
    assertThat(took).allSatisfy(one -> assertThat(one).isLessThan(RELAY_TIMEOUT));
  }

  private @NotNull Duration run(@NotNull UUID member, @NotNull String ops) throws Exception {
    long started = System.nanoTime();
    stage
        .changes(mockMvc, member, ops, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(LOADOUTS_PER_SHIP * OPS_PER_LOADOUT));
    return Duration.ofNanos(System.nanoTime() - started);
  }

  private @NotNull String largest(@NotNull UUID member) {
    UUID ship = stage.ship(member, false);
    return IntStream.range(0, LOADOUTS_PER_SHIP)
        .mapToObj(number ->
            commands.create(member, ship, new LoadoutCreateRequest("Limit " + number, null)).id())
        .flatMap(loadout -> IntStream.range(0, OPS_PER_LOADOUT).mapToObj(op -> op(loadout, op)))
        .collect(Collectors.joining(","));
  }

  private @NotNull String op(@NotNull UUID loadout, int number) {
    UUID gun = number * SLOTS_PER_OP < SLOTS ? stage.gun : stage.otherGun;
    String slots =
        IntStream.range(0, SLOTS_PER_OP)
            .map(offset -> (number * SLOTS_PER_OP + offset) % SLOTS)
            .mapToObj(slot ->
                "{\"slot\":\"%s\",\"itemBt\":\"%s\",\"acquisition\":\"LOOTED\"}"
                    .formatted(slot(slot), gun))
            .collect(Collectors.joining(","));
    return "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":%d,\"slots\":[%s]}"
        .formatted(loadout, number, slots);
  }

  private static @NotNull String slot(int number) {
    return "hardpoint_" + number;
  }
}
