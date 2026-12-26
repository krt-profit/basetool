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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOrgUnitService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOriginService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.CrossedMissionUnits;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Plays a client's batch that names a member's ships or loaners in descending id order against the
 * member's own bulk change, which locks them in ascending order; these batches are dry runs, which
 * take the same locks and write nothing. A batch that releases several mission units runs for real
 * against a writer that locks the units in ascending order.
 */
@SpringBootTest
class ExchangeShipBatchLockOrderTest {

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private ExchangeShipWriteService shipWrites;
  @Autowired private ExchangeLoanerWriteService loanerWrites;
  @Autowired private HangarShipOriginService origins;
  @Autowired private HangarShipOrgUnitService orgUnits;

  /** Removes the members and the ship types with their ships. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;
  private User member;
  private UUID owner;
  private ExchangeCaller caller;

  @BeforeEach
  void setUp() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context)
            .withTag("BatchLock" + UUID.randomUUID())
            .withCommitted(committed);
    member = hangar.user("owner");
    owner = member.getId();
    caller = new ExchangeCaller(owner, "vk-locks", "Lx9_" + "c".repeat(39));
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void aShipBatchAndTheMembersBulkChange_doNotDeadlock() throws Exception {
    ShipType type = hangar.shipType("Gladius", true);
    hangar.ship(member, type);
    hangar.ship(member, type);
    List<UUID> ascending = ships(member);
    ExchangeShipChangeSet batch =
        objectMapper.readValue(
            batch(
                "{\"op\":\"link\",\"externalId\":\"vk-%1$s\",\"shipId\":\"%1$s\"}",
                ascending.reversed(), true),
            ExchangeShipChangeSet.class);

    ExchangeChangeResultDto result =
        race.whileShipIsAwaited(
            ascending.getFirst(),
            LockRace.Caller.of(owner, Roles.KRT_MEMBER),
            () -> origins.bulkChangeOrigin(owner, ascending, ShipOrigin.IN_GAME),
            null,
            () -> shipWrites.apply(caller, batch));

    assertThat(result.applied()).isEqualTo(2);
    assertThat(jdbc.queryForList("SELECT origin FROM ship WHERE owner_id = ?", String.class, owner))
        .containsOnly(ShipOrigin.IN_GAME.name());
  }

  @Test
  void aLoanerBatchAndTheMembersBulkChange_doNotDeadlock() throws Exception {
    hangar.ship(member, hangar.shipType("Polaris", true), HangarFixtures.LOANER);
    hangar.ship(member, hangar.shipType("Mole", true), HangarFixtures.LOANER);
    List<UUID> ascending = ships(member);
    ExchangeLoanerChangeSet batch =
        objectMapper.readValue(
            batch(
                "{\"op\":\"update\",\"loanerId\":\"%s\",\"version\":0,\"fitted\":true}",
                ascending.reversed(), true),
            ExchangeLoanerChangeSet.class);

    ExchangeChangeResultDto result =
        race.whileShipIsAwaited(
            ascending.getFirst(),
            LockRace.Caller.of(owner, Roles.KRT_MEMBER),
            () -> orgUnits.bulkChangeShipOrgUnit(owner, ascending, null),
            null,
            () -> loanerWrites.apply(caller, batch));

    assertThat(result.applied()).isEqualTo(2);
  }

  @Test
  void aShipBatchThatRemovesTheShipsOfTwoUnitsAndAUnitWriter_doNotDeadlock() throws Exception {
    ShipType type = hangar.shipType("Gladius", true);
    List<UUID> removed =
        List.of(hangar.ship(member, type).getId(), hangar.ship(member, type).getId());
    ExchangeShipChangeSet batch =
        objectMapper.readValue(
            batch("{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}", removed, false),
            ExchangeShipChangeSet.class);

    assertReleased(removed, () -> shipWrites.applyConfirmed(caller, batch));
  }

  @Test
  void aLoanerBatchThatHidesTheLoanersOfTwoUnitsAndAUnitWriter_doNotDeadlock() throws Exception {
    List<UUID> hidden =
        List.of(
            hangar.ship(member, hangar.shipType("Polaris", true), HangarFixtures.LOANER).getId(),
            hangar.ship(member, hangar.shipType("Mole", true), HangarFixtures.LOANER).getId());
    ExchangeLoanerChangeSet batch =
        objectMapper.readValue(
            batch("{\"op\":\"hide\",\"loanerId\":\"%s\"}", hidden, false),
            ExchangeLoanerChangeSet.class);

    assertReleased(hidden, () -> loanerWrites.applyConfirmed(caller, batch));
  }

  private void assertReleased(List<UUID> ships, Supplier<ExchangeChangeResultDto> write)
      throws Exception {
    registerClient();
    CrossedMissionUnits units =
        CrossedMissionUnits.carrying(jdbc, committed, ships.getFirst(), ships.getLast());

    ExchangeChangeResultDto result = units.besideAUnitWriter(race, null, write);

    assertThat(result.applied()).isEqualTo(2);
    assertThat(result.detachedFromMissions()).isEqualTo(2);
    assertThat(units.ships()).hasSize(2).containsOnlyNulls();
  }

  /** Registers the caller's client, which a batch that writes journals its changes for. */
  private void registerClient() {
    ExchangeClient client = new ExchangeClient();
    client.setClientId(caller.clientId());
    client.setDisplayName("Lock test");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(EnumSet.of(ExchangeCapability.HANGAR_WRITE));
    committed.exchangeClient(
        context.getBean(ExchangeClientRepository.class).saveAndFlush(client).getId());
  }

  private List<UUID> ships(User holder) {
    return jdbc.queryForList(
        "SELECT id FROM ship WHERE owner_id = ? ORDER BY id", UUID.class, holder.getId());
  }

  private static String batch(String op, List<UUID> ships, boolean dryRun) {
    return ships.stream()
        .map(op::formatted)
        .collect(Collectors.joining(",", "{\"dryRun\":" + dryRun + ",\"ops\":[", "]}"));
  }
}
