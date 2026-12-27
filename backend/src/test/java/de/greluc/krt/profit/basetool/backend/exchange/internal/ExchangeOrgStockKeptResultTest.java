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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto.OpResult;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeRefDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockReads;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/**
 * What an org-stock change set keeps under its idempotency key: neither the client's op ids nor
 * anything of the ops, and yet a repeat gets the first result whole (REQ-XCH-045).
 */
class ExchangeOrgStockKeptResultTest {

  private static final String OP_ID = "op for Mustermann";
  private static final UUID PATCH_CHANGE = UUID.fromString("7b0c6a44-5a3e-4c0c-9a51-0d8c7f0f4a10");

  private final ExchangeChangeSetRunner runner = mock(ExchangeChangeSetRunner.class);
  private final ExchangeKeyedWriteRepository repository = mock(ExchangeKeyedWriteRepository.class);
  private final ExchangeCaller caller =
      new ExchangeCaller(UUID.randomUUID(), "versekit", "installation");
  private final JsonMapper mapper = JsonMapper.builder().build();
  private final ExchangeOrgStockWriteService service =
      new ExchangeOrgStockWriteService(
          mock(ExchangeOrgUnitService.class),
          mock(ExchangeOrgStockRoster.class),
          mock(ExchangeOrgStockTargets.class),
          mock(ExchangeMassChangeGuard.class),
          mock(StockReads.class),
          runner,
          mock(OrgStockPlanner.class),
          mock(OrgStockExecutor.class),
          new ExchangeKeyedWrites(repository, mapper),
          new SimpleMeterRegistry());

  @Test
  void theOpIdsAreNotKeptAndTheRepeatGetsThemBack() {
    ExchangeOrgStockChangeSet changeSet =
        mapper.readValue(
            """
            {"ops":[{"op":"stolen","unit":"11111111-1111-1111-1111-111111111111"},
                    {"op":"note","opId":"op for Mustermann","note":"for Mustermann",
                     "unit":"11111111-1111-1111-1111-111111111111"}],
             "dryRun":false}
            """,
            ExchangeOrgStockChangeSet.class);
    ExchangeChangeResultDto result = refusedByAPatchChange();
    when(runner.run(eq(caller), any(), any(), eq(true))).thenReturn(result);

    ExchangeChangeResultDto first = service.apply(caller, changeSet, "request-1");

    ArgumentCaptor<ExchangeKeyedWrite> kept = ArgumentCaptor.forClass(ExchangeKeyedWrite.class);
    verify(repository).save(kept.capture());
    assertThat(kept.getValue().getResult())
        .isEqualTo(
            "{\"dryRun\":false,\"applied\":1,\"unchanged\":0,\"notApplied\":1,"
                + "\"results\":[{\"index\":1,\"result\":\"rejected\",\"reason\":\"VERSION_CONFLICT\","
                + "\"patchChange\":{\"id\":\"7b0c6a44-5a3e-4c0c-9a51-0d8c7f0f4a10\","
                + "\"label\":\"4.4\"}}],\"offersReduced\":0,\"offersRemoved\":0}");
    when(repository.findByUserIdAndClientIdAndIdempotencyKey(any(), any(), any()))
        .thenReturn(Optional.of(kept.getValue()));

    ExchangeChangeResultDto repeat = service.apply(caller, changeSet, "request-1");

    assertThat(first).isEqualTo(result);
    assertThat(repeat).isEqualTo(result);
    verify(runner, times(1)).run(any(), any(), any(), eq(true));
  }

  /**
   * Builds a result whose second op was refused because of a patch change.
   *
   * @return the result
   */
  private static ExchangeChangeResultDto refusedByAPatchChange() {
    return new ExchangeChangeResultDto(
        false,
        1,
        0,
        1,
        List.of(
            new OpResult(
                1,
                OP_ID,
                "rejected",
                "VERSION_CONFLICT",
                null,
                new ExchangePatchChangeRefDto(PATCH_CHANGE, "4.4"),
                null)),
        0,
        0,
        null,
        null,
        null,
        null);
  }
}
