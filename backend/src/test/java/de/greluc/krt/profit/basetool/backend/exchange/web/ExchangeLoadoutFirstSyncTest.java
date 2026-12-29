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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A first sync too large for one change set (REQ-LXCH-006): it links the loadouts both sides have
 * over all its sets and creates the rest after that. The times are reported, not judged. Writes
 * commit.
 */
@SpringBootTest
class ExchangeLoadoutFirstSyncTest {

  private static final int SHIPS = 100;
  private static final int PER_SHIP = 10;

  /** The loadouts of each ship the server has before the sync. */
  private static final int STORED_PER_SHIP = 5;

  private static final int OPS_PER_SET = 100;
  private static final int SLOTS_PER_LOADOUT = 20;

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Lf" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-first-sync")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    stage.slots(IntStream.range(0, SLOTS_PER_LOADOUT).mapToObj(slot -> "sync_" + slot).toList());
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aSyncOverManySets_linksWhatIsThere_andCreatesTheRestOnce(@NotNull TestReporter reporter)
      throws Exception {
    List<UUID> ships = Stream.generate(() -> stage.ship(member, false)).limit(SHIPS).toList();
    List<UUID> stored =
        ships.stream().flatMap(ship -> stage.loadouts(ship, STORED_PER_SHIP).stream()).toList();
    List<String> links =
        IntStream.range(0, stored.size())
            .mapToObj(number -> link(number, stored.get(number)))
            .toList();
    List<String> creates =
        ships.stream()
            .flatMap(ship ->
                IntStream.range(STORED_PER_SHIP, PER_SHIP).mapToObj(number -> create(ship, number)))
            .toList();

    reporter.publishEntry("link", inSets(links).toString());
    reporter.publishEntry("create", inSets(creates).toString());
    reporter.publishEntry("read", read().toString());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM ship_loadout l JOIN ship s ON s.id = l.ship_id"
                    + " WHERE s.owner_id = ?",
                Integer.class,
                member))
        .isEqualTo(SHIPS * PER_SHIP);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(DISTINCT loadout_id) FROM exchange_loadout_link WHERE user_id = ?",
                Integer.class,
                member))
        .isEqualTo(SHIPS * PER_SHIP);
  }

  private @NotNull List<Duration> inSets(@NotNull List<String> ops) throws Exception {
    List<Duration> took = new ArrayList<>();
    for (List<String> set : ops.stream().gather(Gatherers.windowFixed(OPS_PER_SET)).toList()) {
      long started = System.nanoTime();
      stage
          .changes(mockMvc, member, String.join(",", set), false)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.applied").value(set.size()));
      took.add(Duration.ofNanos(System.nanoTime() - started));
    }
    return took;
  }

  private @NotNull Duration read() throws Exception {
    long started = System.nanoTime();
    mockMvc
        .perform(stage.relayed(get(ExchangeLoadoutStage.LOADOUTS + "?limit=100"), member))
        .andExpect(status().isOk());
    return Duration.ofNanos(System.nanoTime() - started);
  }

  private static @NotNull String link(int number, @NotNull UUID loadout) {
    return "{\"op\":\"link\",\"externalId\":\"stored-%d\",\"loadoutId\":\"%s\"}"
        .formatted(number, loadout);
  }

  private @NotNull String create(@NotNull UUID ship, int number) {
    String slots =
        IntStream.range(0, SLOTS_PER_LOADOUT)
            .mapToObj(slot ->
                "{\"slot\":\"sync_%d\",\"itemBt\":\"%s\",\"acquisition\":\"LOOTED\"}"
                    .formatted(slot, stage.gun))
            .collect(Collectors.joining(","));
    return ("{\"op\":\"create\",\"externalId\":\"%s-%d\",\"shipId\":\"%s\",\"name\":\"Mine %d\","
            + "\"slots\":[%s]}")
        .formatted(ship, number, ship, number, slots);
  }
}
