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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.persistence.EntityManager;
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
    EntityManager entityManager = mock(EntityManager.class);

    new P4kSweeper(entityManager).sweep(catalogue, context);

    assertThat(context.getReport().sweepResult(P4kKind.ITEM).outcome())
        .isEqualTo(P4kSweepOutcome.SKIPPED_PARTIAL);
    verifyNoInteractions(entityManager);
  }
}
