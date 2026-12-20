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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The catalogue freshness the exchange snapshots publish (REQ-CATX-004). */
@ExtendWith(MockitoExtension.class)
class CatalogueFreshnessServiceTest {

  @Mock private P4kImportRunRepository runs;
  @Mock private P4kCorrectionRepository corrections;

  @Test
  void theLatestAppliedRunAndTheLastCorrectionChangeAreReported() {
    P4kImportRun run = new P4kImportRun();
    UUID runId = UUID.randomUUID();
    run.setId(runId);
    run.setBuildVersion("4.4.0-live.123");
    run.setChangeNumber(9_876_543L);
    run.setPatchVersion("4.4.0");
    run.setPatchVersionOrigin(P4kPatchVersionOrigin.PUBLIC_PATCH);
    run.setExportedAt(Instant.parse("2026-12-18T08:00:00Z"));
    run.setAppliedAt(Instant.parse("2026-12-18T09:00:00Z"));
    P4kImportRunKind complete = new P4kImportRunKind();
    complete.setKind(P4kKind.MANUFACTURER);
    complete.setCompleteness(P4kCompleteness.COMPLETE);
    run.setKinds(List.of(complete));
    Instant corrected = Instant.parse("2026-12-19T12:00:00Z");
    when(runs.findFirstByOrderByAppliedAtDesc()).thenReturn(Optional.of(run));
    when(corrections.findLastChangeAt()).thenReturn(Optional.of(corrected));

    CatalogueFreshness freshness =
        new CatalogueFreshnessService(runs, corrections).latestApplied().orElseThrow();

    assertThat(freshness.runId()).isEqualTo(runId);
    assertThat(freshness.buildVersion()).isEqualTo("4.4.0-live.123");
    assertThat(freshness.changeNumber()).isEqualTo(9_876_543L);
    assertThat(freshness.patchVersion()).isEqualTo("4.4.0");
    assertThat(freshness.patchVersionOrigin()).isEqualTo("PUBLIC_PATCH");
    assertThat(freshness.completeness()).isEqualTo(Map.of("MANUFACTURER", "COMPLETE"));
    assertThat(freshness.lastCorrectionChangeAt()).isEqualTo(corrected);
  }

  @Test
  void beforeTheFirstImportThereIsNoFreshness() {
    when(runs.findFirstByOrderByAppliedAtDesc()).thenReturn(Optional.empty());

    assertThat(new CatalogueFreshnessService(runs, corrections).latestApplied()).isEmpty();
  }
}
