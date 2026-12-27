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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** How the range run asks UEX (REQ-TRADE-198). */
@ExtendWith(MockitoExtension.class)
class UexPriceRangeSyncServiceTest {

  private static final String LIVE_VERSION = "5.0.0";

  @Mock private UexClient uexClient;
  @Mock private LiveGameVersionCheck liveVersion;
  @Mock private SyncChunkWriter chunkWriter;
  @Mock private MaterialRepository materials;
  @Mock private MaterialRedirectRepository redirects;
  @Mock private TerminalRepository terminals;
  @Mock private MaterialPriceRepository prices;
  @Mock private TradePriceReports priceReports;
  @Mock private UexCallPause pause;
  @Mock private PriceRangeGauges gauges;
  @Mock private SyncRunProgress progress;

  @InjectMocks private UexPriceRangeSyncService ranges;

  @BeforeEach
  void setUp() {
    lenient()
        .when(chunkWriter.inNewTransaction(any()))
        .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
    lenient()
        .when(uexClient.getCommodityPriceRanges(anyList()))
        .thenReturn(UexClient.FetchResult.partial(List.of()));
  }

  @Test
  void theTerminalsAreAskedTenAtATimeWithAPauseBetweenTwoCalls() {
    when(liveVersion.check()).thenReturn(LIVE_VERSION);
    when(prices.findPricedTerminalUexIds())
        .thenReturn(IntStream.rangeClosed(1, 21).boxed().toList());

    assertThat(ranges.syncPriceRanges()).isZero();

    InOrder calls = inOrder(uexClient, liveVersion, pause, gauges);
    calls.verify(liveVersion).check();
    calls.verify(uexClient).getCommodityPriceRanges(IntStream.rangeClosed(1, 10).boxed().toList());
    calls.verify(pause).betweenCalls();
    calls.verify(uexClient).getCommodityPriceRanges(IntStream.rangeClosed(11, 20).boxed().toList());
    calls.verify(pause).betweenCalls();
    calls.verify(uexClient).getCommodityPriceRanges(List.of(21));
    calls.verify(gauges).refresh();
    calls.verifyNoMoreInteractions();
  }

  @Test
  void anEmptyAnswerForPricedTerminalsLeavesTheRunIncomplete() {
    when(liveVersion.check()).thenReturn(LIVE_VERSION);
    when(prices.findPricedTerminalUexIds()).thenReturn(List.of(1));
    when(uexClient.getCommodityPriceRanges(List.of(1)))
        .thenReturn(UexClient.FetchResult.of(List.of()));

    assertThat(ranges.syncPriceRanges()).isZero();

    verify(progress).invalidateCensus();
  }

  @Test
  void expiredReportsAreDeletedEvenWhenUexDoesNotAnswer() {
    when(liveVersion.check()).thenReturn(null);

    ranges.syncPriceRanges();

    InOrder steps = inOrder(priceReports, liveVersion);
    steps.verify(priceReports).deleteExpired();
    steps.verify(liveVersion).check();
  }

  @Test
  void withoutTheLiveVersionTheRunEndsBeforeItReadsAPrice() {
    when(liveVersion.check()).thenReturn(null);

    assertThat(ranges.syncPriceRanges()).isZero();

    verify(progress).invalidateCensus();
    verify(uexClient, never()).getCommodityPriceRanges(anyList());
    verifyNoInteractions(prices, pause);
  }
}
