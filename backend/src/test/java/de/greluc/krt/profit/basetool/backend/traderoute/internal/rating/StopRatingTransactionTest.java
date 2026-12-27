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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A report holds no database connection while the route data is read, and counts as stored only
 * once its transaction has committed.
 */
class StopRatingTransactionTest {

  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final RouteDataSource data = mock(RouteDataSource.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final StopRatingService service = service();

  @BeforeEach
  void provideTheTerminal() {
    when(data.current()).thenReturn(new RouteWorld().terminals("A").data());
  }

  @Test
  void theRouteDataIsReadBeforeTheTransactionStarts() {
    report();

    InOrder order = inOrder(data, transactions);
    order.verify(data).current();
    order.verify(transactions).getTransaction(any());
  }

  @Test
  void aReportCountsAsStoredOnceItsTransactionHasCommitted() {
    doAnswer(
            _ -> {
              assertThat(storedReports()).isZero();
              return null;
            })
        .when(transactions)
        .commit(any());

    report();

    verify(transactions).commit(any());
    assertThat(storedReports()).isEqualTo(1);
  }

  @Test
  void aReportWhoseCommitFailsIsNotCountedAsStored() {
    doThrow(new TransactionSystemException("commit")).when(transactions).commit(any());

    assertThatThrownBy(this::report).isInstanceOf(TransactionSystemException.class);

    assertThat(storedReports()).isZero();
  }

  private void report() {
    service.report(
        UUID.randomUUID(), new StopRatingRequest(RatingObject.bugs(RouteWorld.id("A")), 3));
  }

  private double storedReports() {
    return meters
        .get("basetool.traderoute.stop.reports")
        .tags("scale", "bugs", "outcome", "stored")
        .counter()
        .count();
  }

  private StopRatingService service() {
    TradeRouteProperties properties = BoundProperties.defaults(TradeRouteProperties.class);
    StopReportMetrics metrics = new StopReportMetrics(meters);
    return new StopRatingService(
        mock(StopRatingRepository.class),
        data,
        new StopRatingBudget(properties, metrics),
        metrics,
        mock(StopRatingNames.class),
        mock(LatestPatchChange.class),
        properties,
        mock(TradeRouteLiveSync.class),
        Clock.fixed(RouteWorld.NOW, ZoneOffset.UTC),
        new TransactionTemplate(transactions));
  }
}
