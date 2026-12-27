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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueReconciliationBusyException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;

/** A UEX twin whose merge gives way to another transaction is tried again (REQ-DATA-034). */
@ExtendWith(MockitoExtension.class)
class UexItemTwinMergerTest {

  private static final UexIdentityCensus CENSUS =
      UexIdentityCensus.of(List.<Integer>of(), id -> id, _ -> null, _ -> null, true);

  private final UUID run = UUID.randomUUID();
  private final UexItemTwins.Twin twin =
      new UexItemTwins.Twin(UUID.randomUUID(), UUID.randomUUID(), UexItemTwinRule.UNIQUE_NAME);

  @Mock private GameItemRepository items;
  @Mock private ItemReconciliationService reconciliation;
  @Mock private SyncReportService reports;
  @Mock private SyncChunkWriter chunkWriter;
  @InjectMocks private UexItemTwinMerger merger;

  @BeforeEach
  void findsTheTwin_andRunsEachMergeInItsTransaction() {
    when(chunkWriter.inNewTransaction(any()))
        .thenReturn(List.of(twin))
        .thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
  }

  @Test
  void aMergeThatGivesWay_isTriedAgain_andCountsAsApplied() {
    when(reconciliation.mergeUexTwin(twin, CENSUS, run))
        .thenThrow(new CatalogueReconciliationBusyException())
        .thenThrow(new CannotAcquireLockException("lock timeout"))
        .thenThrow(new PessimisticLockingFailureException("deadlock detected"))
        .thenReturn(true);

    assertThat(merger.mergeTwins(List.of(), CENSUS, run)).isEqualTo(1);

    verify(reports, never()).recordFailed(1);
    verify(reports).recordApplied(1);
  }

  @Test
  void aMergeThatStaysBusy_failsAfterFiveAttempts_withAWarningOnly() {
    when(reconciliation.mergeUexTwin(twin, CENSUS, run))
        .thenThrow(new CatalogueReconciliationBusyException());

    Logger mergerLog = (Logger) LoggerFactory.getLogger(UexItemTwinMerger.class);
    ListAppender<ILoggingEvent> logged = new ListAppender<>();
    logged.start();
    mergerLog.addAppender(logged);
    try {
      assertThat(merger.mergeTwins(List.of(), CENSUS, run)).isZero();
    } finally {
      mergerLog.detachAppender(logged);
    }

    verify(reconciliation, times(5)).mergeUexTwin(twin, CENSUS, run);
    verify(reports).recordFailed(1);
    assertThat(logged.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage()).contains(twin.twinId().toString());
          assertThat(event.getThrowableProxy()).isNull();
        });
  }

  @Test
  void aMergeThatFailsForAnotherReason_isNotTriedAgain() {
    when(reconciliation.mergeUexTwin(twin, CENSUS, run))
        .thenThrow(new DataIntegrityViolationException("foreign key"));

    assertThat(merger.mergeTwins(List.of(), CENSUS, run)).isZero();

    verify(reconciliation).mergeUexTwin(twin, CENSUS, run);
    verify(reports).recordFailed(1);
  }
}
