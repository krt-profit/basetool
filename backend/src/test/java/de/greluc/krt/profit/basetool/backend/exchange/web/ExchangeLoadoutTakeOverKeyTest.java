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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.LOADOUTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * A take-over sent again under its {@code Idempotency-Key} after its answer was lost (REQ-LXCH-009,
 * REQ-XCH-020). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutTakeOverKeyTest {

  private static final String KEY = "take-over-key-1";

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutSharing sharing;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID otherMember;
  private UUID owner;
  private UUID ship;
  private UUID theirs;
  private String code;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures seed =
        HangarFixtures.of(context).withTag("Lt" + UUID.randomUUID()).withCommitted(committed);
    member = seed.member("copy-member").getId();
    otherMember = seed.member("copy-other-member").getId();
    owner = seed.member("copy-owner").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    theirs =
        commands
            .create(owner, stage.ship(owner, false), new LoadoutCreateRequest("Theirs", null))
            .id();
    code = sharing.share(owner, theirs).code().value();
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aRepeat_answersTheFirstCopy_whenItIsRenamedAndTheShareEnded() throws Exception {
    UUID first = copied(stage, member, ship, KEY);
    commands.changeLabel(member, first, new LoadoutLabelRequest("Renamed", null, 0L));
    sharing.end(owner, theirs);

    takeOver(stage, member, ship, KEY)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loadoutId").value(first.toString()))
        .andExpect(jsonPath("$.name").value("Renamed"))
        .andExpect(jsonPath("$.version").value(1));

    assertThat(loadouts(ship)).containsExactly(first);
    assertThat(journaled()).containsExactly(first.toString());
  }

  @Test
  void aKey_countsPerMemberAndClient() throws Exception {
    ExchangeLoadoutStage otherClient = new ExchangeLoadoutStage(context, committed);
    UUID otherShip = stage.ship(otherMember, false);

    assertThat(
            List.of(
                copied(stage, member, ship, KEY),
                copied(stage, member, ship, "take-over-key-2"),
                copied(otherClient, member, ship, KEY),
                copied(stage, otherMember, otherShip, KEY)))
        .doesNotHaveDuplicates();
    assertThat(loadouts(ship)).hasSize(3);
    assertThat(loadouts(otherShip)).hasSize(1);
  }

  @Test
  void aRepeat_copiesAgain_onceTheFirstCopyIsDeleted() throws Exception {
    UUID first = copied(stage, member, ship, KEY);
    commands.delete(member, first);

    UUID second = copied(stage, member, ship, KEY);

    assertThat(second).isNotEqualTo(first);
    assertThat(loadouts(ship)).containsExactly(second);
    assertThat(copied(stage, member, ship, KEY)).isEqualTo(second);
  }

  @Test
  void aRepeatBesideTheFirst_waitsForIt_andAnswersItsCopy() throws Exception {
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<UUID> first = race.hold(null, this::copiedUnderTheKey);
      Future<UUID> second = race.startWaiting(null, this::copiedUnderTheKey);

      assertThat(first.commit()).isEqualTo(LockRace.finish(second));
    }

    assertThat(loadouts(ship)).hasSize(1);
  }

  @Test
  void aRepeat_copiesAgain_whenItsCopyIsDeletedBetweenTheKeyAndTheCopy() throws Exception {
    UUID first = copied(stage, member, ship, KEY);
    UUID second;
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<Void> delete =
          race.hold(
              null,
              () -> {
                commands.delete(member, first);
                // A read of the copy waits here, while the lookup of its key still finds the row.
                jdbc.execute("LOCK TABLE ship_loadout IN ACCESS EXCLUSIVE MODE");
                return null;
              });
      Future<UUID> repeat = race.startWaiting(null, this::copiedUnderTheKey);
      delete.commit();
      second = LockRace.finish(repeat);
    }

    assertThat(second).isNotEqualTo(first);
    assertThat(loadouts(ship)).containsExactly(second);
  }

  @Test
  void aTakeOverWhoseShipAnotherWriteHolds_isRefused_andWorksLaterUnderTheSameKey()
      throws Exception {
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<?> other = race.hold(null, () -> jdbc.queryForList(LockOrderProbe.SHIP, ship));

      takeOver(stage, member, ship, KEY)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("HANGAR_LOANERS_BUSY"));

      other.commit();
    }
    assertThat(loadouts(ship)).isEmpty();

    UUID copy = copied(stage, member, ship, KEY);

    assertThat(loadouts(ship)).containsExactly(copy);
  }

  @Test
  void aKeyOfTheWrongShape_isRefused_andCopiesNothing() throws Exception {
    takeOver(stage, member, ship, "short").andExpect(status().isBadRequest());

    assertThat(loadouts(ship)).isEmpty();
  }

  private @NotNull UUID copiedUnderTheKey() {
    try {
      return copied(stage, member, ship, KEY);
    } catch (Exception failed) {
      throw new AssertionError("The take-over failed", failed);
    }
  }

  private @NotNull UUID copied(
      @NotNull ExchangeLoadoutStage by,
      @NotNull UUID holder,
      @NotNull UUID onto,
      @NotNull String key)
      throws Exception {
    String answer =
        takeOver(by, holder, onto, key)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(JsonPath.read(answer, "$.loadoutId"));
  }

  private @NotNull ResultActions takeOver(
      @NotNull ExchangeLoadoutStage by,
      @NotNull UUID holder,
      @NotNull UUID onto,
      @NotNull String key)
      throws Exception {
    return mockMvc.perform(
        by.relayed(
            post(LOADOUTS + "/take-over")
                .header(ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"shipId\":\"%s\"}".formatted(code, onto)),
            holder));
  }

  private @NotNull List<UUID> loadouts(@NotNull UUID onShip) {
    return jdbc.queryForList("SELECT id FROM ship_loadout WHERE ship_id = ?", UUID.class, onShip);
  }

  private @NotNull List<String> journaled() {
    return jdbc.queryForList(
        "SELECT entity_key FROM exchange_journal WHERE user_id = ?", String.class, member);
  }
}
