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

package de.greluc.krt.profit.basetool.backend.travel.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** When the geometry is read again and what a computation in progress sees (REQ-TRADE-043). */
@ExtendWith(MockitoExtension.class)
class TravelGeometryKeeperTest {

  private static final Instant START = Instant.parse("2954-01-01T00:00:00Z");
  private static final TravelCatalogueFacts BEFORE = facts(1);
  private static final TravelCatalogueFacts AFTER = facts(2);

  @Mock private TravelCatalogueReader catalogue;
  @Mock private Clock clock;

  private final TravelProperties properties = BoundProperties.defaults(TravelProperties.class);
  private TravelGeometryKeeper keeper;

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenReturn(START);
    keeper =
        new TravelGeometryKeeper(catalogue, properties, clock, new RecordingTransactionManager());
  }

  @Test
  @DisplayName("callers share one geometry that is built once, at startup")
  void theGeometryIsBuiltOnce() {
    when(catalogue.read()).thenReturn(BEFORE);

    keeper.onStartup();

    assertThat(keeper.current()).isSameAs(keeper.current());
    verify(catalogue, times(1)).read();
  }

  @Test
  @DisplayName("a change replaces the geometry at once and leaves the one in use as it was")
  void aChangeReplacesTheGeometry() {
    when(catalogue.read()).thenReturn(BEFORE, AFTER);
    TravelGeometry inUse = keeper.current();
    final String version = inUse.version();

    announceAChange();

    verify(catalogue, times(2)).read();
    assertThat(keeper.current().version()).isNotEqualTo(version);
    assertThat(inUse.version()).isEqualTo(version);
  }

  @Test
  @DisplayName("a job that holds no transaction replaces the geometry when it announces")
  void aJobWithoutATransactionReplacesTheGeometry() {
    when(catalogue.read()).thenReturn(BEFORE, AFTER);
    keeper.current();
    TransactionTemplate job = new TransactionTemplate(new RecordingTransactionManager());
    job.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);

    job.executeWithoutResult(_ -> {
      announceAChange();

      verify(catalogue, times(2)).read();
    });

    assertThat(keeper.current().version()).isEqualTo(versionOf(AFTER));
  }

  @Test
  @DisplayName("a change that alters nothing keeps the geometry")
  void anEmptyChangeKeepsTheGeometry() {
    when(catalogue.read()).thenReturn(BEFORE, facts(1));
    TravelGeometry first = keeper.current();

    announceAChange();

    assertThat(keeper.current()).isSameAs(first);
  }

  @Test
  @DisplayName("a change announced while the data is read leads to another read")
  void aChangeDuringTheReadIsNotLost() {
    when(catalogue.read())
        .thenAnswer(_ -> {
          announceAChange();
          return BEFORE;
        })
        .thenReturn(AFTER);

    keeper.current();

    assertThat(keeper.current().version()).isEqualTo(versionOf(AFTER));
  }

  @Test
  @DisplayName("a geometry past its age is read again")
  void anAgedGeometryIsReadAgain() {
    when(catalogue.read()).thenReturn(BEFORE, AFTER);
    keeper.current();
    Duration maxAge = properties.geometry().maxAge();

    when(clock.instant()).thenReturn(START.plus(maxAge).minusMillis(1));
    assertThat(keeper.current().version()).isEqualTo(versionOf(BEFORE));

    when(clock.instant()).thenReturn(START.plus(maxAge));
    assertThat(keeper.current().version()).isEqualTo(versionOf(AFTER));
  }

  @Test
  @DisplayName("a failed rebuild fails no change and serves no stale geometry")
  void aFailedRebuildIsRepeatedByTheNextCaller() {
    when(catalogue.read())
        .thenReturn(BEFORE)
        .thenThrow(new IllegalStateException("down"))
        .thenThrow(new IllegalStateException("still down"))
        .thenReturn(AFTER);
    keeper.current();

    announceAChange();

    assertThatIllegalStateException().isThrownBy(keeper::current);
    assertThat(keeper.current().version()).isEqualTo(versionOf(AFTER));
  }

  /** Runs both listeners in their order. */
  private void announceAChange() {
    keeper.onDataChanging();
    keeper.onDataChanged();
  }

  private static TravelCatalogueFacts facts(double x) {
    return new TravelFactsBuilder().planet("hurston", x, 1.0).build();
  }

  private static String versionOf(TravelCatalogueFacts facts) {
    return StarmapGeometry.of(facts, new TravelTimes(10, 300)).version();
  }
}
