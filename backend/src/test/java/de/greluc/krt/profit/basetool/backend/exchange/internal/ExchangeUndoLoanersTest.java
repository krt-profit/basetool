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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto.LostLoadout;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LostLoadouts;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * What an undo tells of the loadouts that go with a loaner it ends (REQ-LXCH-008, REQ-LOADOUT-055).
 * Under the applied matrix a Kraken grants a Polaris. Runs in a rolled-back transaction, so the
 * matrix never reaches another test and the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class ExchangeUndoLoanersTest {

  @Autowired private ApplicationContext context;
  @Autowired private ExchangeShipWriteService shipWrites;
  @Autowired private ExchangeLoadoutWriteService loadoutWrites;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private ExchangeBulkUndoStep bulkUndoStep;
  @Autowired private ExchangeBulkUndoRunRepository runs;
  @Autowired private ExchangeClientRepository clients;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper objectMapper;

  private ShipType kraken;
  private ShipType polaris;
  private ExchangeClient client;
  private ExchangeCaller caller;
  private UUID admin;

  @BeforeEach
  void setUp() {
    HangarFixtures seed = HangarFixtures.of(context).withTag("Xul" + UUID.randomUUID());
    kraken = seed.shipType("Kraken", false);
    polaris = seed.shipType("Polaris", true);
    LoanerMatrixFixture.reset(context)
        .apply(
            new String[][] {{"Kraken", "Polaris"}},
            Map.of("Kraken", List.of(kraken), "Polaris", List.of(polaris)));
    client = new ExchangeClient();
    client.setClientId("vk-" + UUID.randomUUID().toString().substring(0, 8));
    client.setDisplayName("VerseKit");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(EnumSet.of(ExchangeCapability.CONNECT));
    client = clients.saveAndFlush(client);
    caller =
        new ExchangeCaller(
            seed.member("ada").getId(), client.getClientId(), "Kx9_" + "u".repeat(39));
    admin = seed.member("admin").getId();
  }

  @AfterEach
  void signOut() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void theMembersUndo_namesTheLoadoutsOfTheLoanerItEnds_andSendsNoNotice() {
    ships(add("vk-1"));
    LostLoadouts.give(jdbc, loaner(), 2);

    ExchangeUndoResultDto result = membersUndo();

    assertThat(loaners()).isZero();
    assertThat(result.lostLoadouts())
        .containsExactly(
            new LostLoadout("Secret name 1", polaris.getName()),
            new LostLoadout("Secret name 2", polaris.getName()));
    assertThat(result.lostLoadoutsTotal()).isEqualTo(2);
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  @Test
  void anAdministratorsUndo_sendsTheMemberTheNotice() {
    ships(add("vk-1"));
    LostLoadouts.give(jdbc, loaner(), 2);
    actAs(admin);

    LostLoadouts.announcedAtCommit(() ->
        undoService.undoWithinRun(
            caller.member(), client, hourAgo(), null, null, UUID.randomUUID()));

    assertThat(loaners()).isZero();
    assertThat(LostLoadouts.told(events))
        .containsExactly(LostLoadouts.notice(caller.member(), polaris.getName(), 2));
  }

  @Test
  void anAdministratorsBulkUndo_sendsTheNoticeForTheirOwnHangarAsWell() {
    ships(add("vk-1"));
    LostLoadouts.give(jdbc, loaner(), 2);
    actAs(caller.member());

    LostLoadouts.announcedAtCommit(() ->
        undoService.undoWithinRun(
            caller.member(), client, hourAgo(), null, null, UUID.randomUUID()));

    assertThat(LostLoadouts.told(events))
        .containsExactly(LostLoadouts.notice(caller.member(), polaris.getName(), 2));
  }

  @Test
  void aShipThatStaysForTheMembersOwnLoadout_isKeptOnTheRunWithThatReason() {
    ships(add("vk-1"));
    LostLoadouts.give(jdbc, granting(), 1);
    ExchangeBulkUndoRun run = run();
    actAs(admin);

    bulkUndoStep.processMember(run, client, caller.member());
    entityManager.flush();

    assertThat(
            jdbc.queryForList(
                "SELECT reason FROM exchange_bulk_undo_skip WHERE run_id = ?",
                String.class,
                run.getId()))
        .containsExactly("HOLDS_OWN_LOADOUTS");
  }

  @Test
  void aLoanerAnotherShipOfTheUndoGrants_keepsItsLoadouts() {
    UUID former = new UUID(-1L, ThreadLocalRandom.current().nextLong());
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, insurance, fitted, owner_id, origin)"
            + " VALUES (?, 0, ?, 'LTI', FALSE, ?, 'PLEDGE')",
        former,
        kraken.getId(),
        caller.member());
    ships(add("vk-1"), "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}".formatted(former));
    UUID loaner = loaner();
    LostLoadouts.give(jdbc, loaner, 1);

    ExchangeUndoResultDto result = membersUndo();

    assertThat(result.restored()).isEqualTo(2);
    assertThat(result.lostLoadouts()).isEmpty();
    assertThat(loaner()).isEqualTo(loaner);
    assertThat(loadoutsOn(loaner)).isEqualTo(1);
  }

  @Test
  void theClientsOwnLoadoutOnTheLoaner_isTakenBack_andNotNamedAsLost() {
    jdbc.update(
        """
        INSERT INTO ship_type_loadout_port (id, ship_type_id, parent_id, position, name, min_size,
          max_size, types, flags, port_tags, required_tags, game_item_id)
        VALUES (?, ?, NULL, 0, 'nose', 2, 2, ARRAY['WeaponGun'], '{}', '{}', '{}', NULL)
        """,
        UUID.randomUUID(),
        polaris.getId());
    ships(add("vk-1"));
    ExchangeLoadoutChangeSet create =
        objectMapper.readValue(
            """
            {"ops":[{"op":"create","externalId":"new","loanerId":"%s","name":"Theirs"}]}
            """
                .formatted(loaner()),
            ExchangeLoadoutChangeSet.class);
    assertThat(loadoutWrites.apply(caller, create).applied()).isEqualTo(1);
    readAgain();

    ExchangeUndoResultDto result = membersUndo();

    assertThat(loaners()).isZero();
    assertThat(result.skipped()).isEmpty();
    assertThat(result.restored()).isEqualTo(2);
    assertThat(result.lostLoadouts()).isEmpty();
  }

  private @NotNull ExchangeUndoResultDto membersUndo() {
    actAs(caller.member());
    ExchangeUndoResultDto[] result = new ExchangeUndoResultDto[1];
    LostLoadouts.announcedAtCommit(
        () -> result[0] = undoService.undo(caller.member(), client.getClientId(), hourAgo()));
    entityManager.flush();
    return result[0];
  }

  private static @NotNull Instant hourAgo() {
    return Instant.now().minus(1, ChronoUnit.HOURS);
  }

  private @NotNull String add(@NotNull String externalId) {
    return "{\"op\":\"upsert\",\"externalId\":\"%s\",\"shipType\":{\"bt\":\"%s\"},\"insurance\":{\"kind\":\"LTI\"}}"
        .formatted(externalId, kraken.getId());
  }

  private void ships(@NotNull String... ops) {
    ExchangeShipChangeSet changes =
        objectMapper.readValue(
            "{\"ops\":[" + String.join(",", ops) + "]}", ExchangeShipChangeSet.class);
    assertThat(shipWrites.apply(caller, changes).applied()).isEqualTo(ops.length);
    readAgain();
  }

  /** Drops the written entities, whose place in the journal the database generates. */
  private void readAgain() {
    entityManager.flush();
    entityManager.clear();
  }

  private @NotNull ExchangeBulkUndoRun run() {
    return runs.saveAndFlush(
        ExchangeBulkUndoRun.builder()
            .id(UUID.randomUUID())
            .exchangeClientId(client.getId())
            .clientId(client.getClientId())
            .since(hourAgo())
            .status(ExchangeBulkUndoStatus.RUNNING)
            .requestedBy(admin)
            .startedAt(Instant.now())
            .membersTotal(1)
            .build());
  }

  private @NotNull UUID granting() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ?",
            UUID.class,
            caller.member(),
            kraken.getId()));
  }

  private @NotNull UUID loaner() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
            UUID.class,
            caller.member()));
  }

  private int loaners() {
    return count(
        "SELECT COUNT(*) FROM ship WHERE origin = 'LOANER' AND owner_id = ?", caller.member());
  }

  private int loadoutsOn(@NotNull UUID ship) {
    return count("SELECT COUNT(*) FROM ship_loadout WHERE ship_id = ?", ship);
  }

  private int count(@NotNull String sql, @NotNull UUID id) {
    entityManager.flush();
    return Objects.requireNonNull(jdbc.queryForObject(sql, Integer.class, id));
  }

  private static void actAs(@NotNull UUID user) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .subject(user.toString())
                    .build()));
  }
}
