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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The sweep's own check of the listed GUIDs, whatever the head says of the kind (REQ-P4K-011). */
class P4kSweeperTest {

  @Test
  void aRecordWithoutAReadableGuid_keepsItsKind_alsoWhenTheHeadCallsItComplete() {
    P4kCatalogue catalogue = mock(P4kCatalogue.class);
    when(catalogue.head())
        .thenReturn(
            new P4kCatalogueHead(
                null,
                null,
                Map.of(
                    P4kKind.ITEM.getCatalogueField(),
                    new P4kKindCompleteness(P4kKindCompleteness.COMPLETE, null)),
                true));
    P4kRecord readable = mock(P4kRecord.class);
    when(readable.parsedGuid()).thenReturn(UUID.randomUUID());
    when(catalogue.records(any())).thenReturn(List.of());
    doReturn(List.of(readable, mock(P4kRecord.class))).when(catalogue).records(P4kKind.ITEM);
    P4kImportContext context =
        P4kImportContext.forApply(
            catalogue,
            Instant.EPOCH,
            UUID.randomUUID(),
            new P4kApplyChoices(false, false, false),
            Set.of());
    P4kKnownRow unlisted =
        new P4kKnownRow(UUID.randomUUID(), UUID.randomUUID(), null, "Unlisted", false, false);
    P4kKeyedRow stored = mock(P4kKeyedRow.class);
    TypedQuery<P4kKnownRow> live = queryOf(unlisted);
    TypedQuery<P4kKeyedRow> byId = queryOf(stored);
    EntityManager entityManager = mock(EntityManager.class);
    when(entityManager.createQuery(anyString(), eq(P4kKnownRow.class))).thenReturn(live);
    when(entityManager.createQuery(anyString(), eq(P4kKeyedRow.class))).thenReturn(byId);

    new P4kSweeper(entityManager).sweep(catalogue, context);

    assertThat(context.getReport().sweepResult(P4kKind.ITEM).outcome())
        .isEqualTo(P4kSweepOutcome.SKIPPED_PARTIAL);
    verify(stored, never()).setP4kDeletedAt(any());
  }

  /**
   * Mocks a query that finds one row.
   *
   * @param row the row
   * @param <T> the row type
   * @return the query
   */
  @SuppressWarnings("unchecked")
  private static <T> TypedQuery<T> queryOf(T row) {
    TypedQuery<T> query = mock(TypedQuery.class);
    when(query.setParameter(anyString(), any())).thenReturn(query);
    when(query.getResultList()).thenReturn(List.of(row));
    return query;
  }
}
