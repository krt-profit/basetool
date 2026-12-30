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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the latest applied P4K import run and the last P4K correction change (REQ-CATX-004). */
@Service
@RequiredArgsConstructor
class CatalogueFreshnessService implements CatalogueFreshnessReader {

  private final P4kImportRunRepository runs;
  private final P4kCorrectionRepository corrections;

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public Optional<String> latestBuildVersion() {
    return runs.findLatestBuildVersion();
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public Optional<CatalogueFreshness> latestApplied() {
    return runs.findFirstByOrderByAppliedAtDesc().map(this::freshnessOf);
  }

  /**
   * Builds the freshness of a run.
   *
   * @param run the latest applied run
   * @return its freshness with the last correction change
   */
  @NotNull
  private CatalogueFreshness freshnessOf(@NotNull P4kImportRun run) {
    Map<String, String> completeness = new TreeMap<>();
    for (P4kImportRunKind kind : run.getKinds()) {
      completeness.put(kind.getKind().name(), kind.getCompleteness().name());
    }
    P4kPatchVersionOrigin origin = run.getPatchVersionOrigin();
    return new CatalogueFreshness(
        run.getId(),
        run.getBuildVersion(),
        run.getChangeNumber(),
        run.getPatchVersion(),
        origin == null ? null : origin.name(),
        run.getExportedAt(),
        run.getAppliedAt(),
        completeness,
        corrections.findLastChangeAt().orElse(null));
  }
}
