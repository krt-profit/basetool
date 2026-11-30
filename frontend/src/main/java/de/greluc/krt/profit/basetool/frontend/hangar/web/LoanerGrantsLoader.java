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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ConceptLoanerGrants;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipTypeLoanersDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Reads the loaners each concept ship type grants for the ship dialogs of „Meine Schiffe" and the
 * admin member hangar, whose type picker names them in the hint „Gewährt Loaner: …"
 * (REQ-HANGAR-042). A failed read leaves the hint without the loaners.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoanerGrantsLoader {

  /** Reads the loaner grants. */
  private final HangarBackendClient hangarClient;

  /** Runs the read beside the page's other reads. */
  private final ParallelPageLoader parallelPageLoader;

  /**
   * Reads the loaners of each concept ship type in parallel to the page's other reads.
   *
   * @return the grants, {@link ConceptLoanerGrants#NONE} when the backend fails
   */
  @NotNull
  public CompletableFuture<ConceptLoanerGrants> load() {
    return parallelPageLoader
        .<ConceptLoanerGrants>loadAsync(() ->
            ConceptLoanerGrants.of(
                Objects.requireNonNullElse(
                    hangarClient.loanerGrants(), List.<ShipTypeLoanersDto>of())))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to read the loaners of the concept ship types", e);
          return ConceptLoanerGrants.NONE;
        });
  }
}
