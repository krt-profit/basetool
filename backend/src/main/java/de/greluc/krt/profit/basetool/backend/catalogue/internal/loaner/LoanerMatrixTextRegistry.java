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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers the texts of a kept revision (REQ-HANGAR-027): a text the matrix has not held before
 * starts open, and a known text keeps what an administrator decided about it.
 */
@Component
@RequiredArgsConstructor
class LoanerMatrixTextRegistry {

  private final LoanerMatrixTextRepository texts;

  /**
   * Adds every ship and loaner text of the rows the matrix does not know yet as an open text,
   * inside the keeping read's transaction, which the sync coordinator serialises.
   *
   * @param rows the kept revision's rows
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void register(@NotNull List<LoanerMatrixRowText> rows) {
    Set<String> shipTexts =
        rows.stream()
            .map(LoanerMatrixRowText::shipText)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    Set<String> loanerTexts =
        rows.stream()
            .flatMap(row -> row.loanerTexts().stream())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    registerNew(LoanerTextKind.SHIP, shipTexts);
    registerNew(LoanerTextKind.LOANER, loanerTexts);
  }

  /**
   * Saves the texts of one kind not stored yet as open texts.
   *
   * @param kind the cell the texts come from
   * @param candidates the distinct texts of that kind
   */
  private void registerNew(@NotNull LoanerTextKind kind, @NotNull Set<String> candidates) {
    if (candidates.isEmpty()) {
      return;
    }
    Set<String> known =
        texts.findByKindAndTextIn(kind, candidates).stream()
            .map(LoanerMatrixText::getText)
            .collect(Collectors.toSet());
    texts.saveAll(
        candidates.stream()
            .filter(candidate -> !known.contains(candidate))
            .map(candidate -> LoanerMatrixText.open(kind, candidate))
            .toList());
  }
}
