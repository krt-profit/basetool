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

import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.EnumSet;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Every reason an undo skips an entry for fits the row a bulk undo keeps of it (REQ-XCH-034). */
@SpringBootTest
@Transactional
class ExchangeBulkUndoSkipReasonTest {

  @Autowired private ApplicationContext context;
  @Autowired private ExchangeClientRepository clients;
  @Autowired private ExchangeBulkUndoRunRepository runs;
  @Autowired private ExchangeBulkUndoSkipRepository skips;
  @Autowired private JdbcTemplate jdbc;

  @ParameterizedTest
  @ValueSource(
      strings = {
        ExchangeUndoService.CHANGED_AFTERWARDS,
        ExchangeUndoService.GONE,
        ExchangeUndoService.ACTIVE_LOADOUT_GONE,
        ExchangeUndoService.HOLDS_OWN_LOADOUTS,
        ExchangeUndoService.STOCK_BOOKED
      })
  void theReason_isKeptOnTheRun(@NotNull String reason) {
    UUID member =
        HangarFixtures.of(context).withTag("Xsr" + UUID.randomUUID()).member("skipped").getId();
    UUID run = run(member);

    skips.saveAndFlush(
        ExchangeBulkUndoSkip.builder()
            .id(UUID.randomUUID())
            .runId(run)
            .userId(member)
            .resource(ExchangeResource.LOADOUT)
            .reason(reason)
            .build());

    assertThat(
            jdbc.queryForObject(
                "SELECT reason FROM exchange_bulk_undo_skip WHERE run_id = ?", String.class, run))
        .isEqualTo(reason);
  }

  private @NotNull UUID run(@NotNull UUID admin) {
    ExchangeClient client = new ExchangeClient();
    client.setClientId("vk-" + UUID.randomUUID().toString().substring(0, 8));
    client.setDisplayName("VerseKit");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(EnumSet.of(ExchangeCapability.CONNECT));
    client = clients.saveAndFlush(client);
    return runs.saveAndFlush(
            ExchangeBulkUndoRun.builder()
                .id(UUID.randomUUID())
                .exchangeClientId(client.getId())
                .clientId(client.getClientId())
                .since(Instant.now())
                .status(ExchangeBulkUndoStatus.RUNNING)
                .requestedBy(admin)
                .startedAt(Instant.now())
                .membersTotal(1)
                .build())
        .getId();
  }
}
