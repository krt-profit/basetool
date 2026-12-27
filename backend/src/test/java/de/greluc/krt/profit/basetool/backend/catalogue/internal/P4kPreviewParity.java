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

import jakarta.persistence.EntityManager;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ObjectNode;

/**
 * Compares the preview of a catalogue with its APPLY (REQ-P4K-007).
 *
 * @param runs starts the imports
 * @param changes reads the report of an APPLY
 * @param entityManager writes and forgets the entities
 */
record P4kPreviewParity(
    @NotNull P4kImportRuns runs,
    @NotNull P4kImportChangeRepository changes,
    @NotNull EntityManager entityManager) {

  /**
   * Previews a catalogue, applies it with "create new items and ships", which a preview counts, and
   * asserts that both report the same rows with the same values, the same counts and the same
   * sweeps.
   *
   * @param root the catalogue tree
   * @return the report rows
   */
  @NotNull
  List<String> assertAgrees(@NotNull ObjectNode root) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    detach();
    P4kImportService.P4kPreview preview = runs.previewWithReport(catalogue);
    detach();

    P4kImportResultDto applied = runs.apply(catalogue, true);

    List<String> report = P4kImportRuns.rows(P4kImportRuns.report(changes, applied.runId()));
    assertThat(P4kImportRuns.rows(preview.changes())).containsExactlyInAnyOrderElementsOf(report);
    assertThat(preview.result())
        .usingRecursiveComparison()
        .ignoringFields("dryRun", "runId", "basedOnRunId")
        .isEqualTo(applied);
    return report;
  }

  /** Writes the pending rows and forgets them, as a run's own transaction starts. */
  private void detach() {
    entityManager.flush();
    entityManager.clear();
  }
}
