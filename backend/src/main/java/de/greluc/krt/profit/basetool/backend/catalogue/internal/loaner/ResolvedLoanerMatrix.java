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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One kept revision read through the current mappings of its texts (REQ-HANGAR-031,
 * REQ-HANGAR-032): each row with the ship types its texts are confirmed to, and how many of the
 * revision's distinct texts are still open.
 *
 * @param rows the revision's rows in table order
 * @param openTexts how many distinct texts of the revision are neither confirmed nor ignored
 */
record ResolvedLoanerMatrix(@NotNull @Unmodifiable List<Row> rows, int openTexts) {

  /** The reading of no revision: before the first applied one. */
  static final ResolvedLoanerMatrix NONE = new ResolvedLoanerMatrix(List.of(), 0);

  /**
   * Copies the rows so the reading stays immutable.
   *
   * @param rows the revision's rows
   * @param openTexts how many distinct texts are open
   */
  ResolvedLoanerMatrix {
    rows = List.copyOf(rows);
  }

  /**
   * Lists the rows as the article writes them.
   *
   * @return the rows' texts in table order
   */
  @NotNull
  List<LoanerMatrixRowText> texts() {
    return rows.stream().map(Row::text).toList();
  }

  /**
   * Lists the distinct texts the revision holds, its ship texts and its loaner texts.
   *
   * @return the texts' keys
   */
  @NotNull
  Set<LoanerTextKey> textKeys() {
    Set<LoanerTextKey> keys = new LinkedHashSet<>();
    for (Row row : rows) {
      keys.add(new LoanerTextKey(LoanerTextKind.SHIP, row.text().shipText()));
      row.text()
          .loanerTexts()
          .forEach(loaner -> keys.add(new LoanerTextKey(LoanerTextKind.LOANER, loaner)));
    }
    return keys;
  }

  /**
   * Lists the ship types the revision names as granting loaners: those a confirmed ship text of a
   * row with loaners maps to, whatever its loaner texts resolve to.
   *
   * @return the ship types, each once
   */
  @NotNull
  Set<UUID> grantingTypes() {
    Set<UUID> granting = new LinkedHashSet<>();
    rows.stream()
        .filter(row -> !row.text().loanerTexts().isEmpty())
        .forEach(row -> granting.addAll(row.shipTypes()));
    return granting;
  }

  /**
   * Lists every resolved pair of the revision: each ship type a row's ship text maps to with each
   * loaner type its loaner texts map to.
   *
   * @return the pairs, each once
   */
  @NotNull
  Set<LoanerPair> pairs() {
    Set<LoanerPair> pairs = new LinkedHashSet<>();
    rows.forEach(row -> pairs.addAll(row.pairs()));
    return pairs;
  }

  /**
   * Lists the resolved pairs a row with the given texts and mark names; rows with the same texts
   * read alike.
   *
   * @param text a row as the article writes it
   * @return the row's pairs, empty when the revision holds no such row
   */
  @NotNull
  Set<LoanerPair> pairsOf(@NotNull LoanerMatrixRowText text) {
    return rows.stream()
        .filter(row -> row.text().equals(text))
        .findFirst()
        .map(Row::pairs)
        .orElse(Set.of());
  }

  /**
   * Whether the revision names a pair, or may still name it once its open texts are confirmed: a
   * row with loaners whose ship text maps to the pair's ship type or is open, and one of whose
   * loaner texts maps to the pair's loaner type or is open.
   *
   * @param pair the granting type and the loaner type asked about
   * @return {@code false} only when no confirmation of an open text can make the revision name it
   */
  boolean mayName(@NotNull LoanerPair pair) {
    return rows.stream()
        .filter(row -> !row.text().loanerTexts().isEmpty())
        .anyMatch(row ->
            (row.shipTextOpen() || row.shipTypes().contains(pair.shipTypeId()))
                && (row.loanerTextOpen() || row.loanerTypes().contains(pair.loanerTypeId())));
  }

  /**
   * One row read through the mappings.
   *
   * @param text the row as the article writes it
   * @param shipTypes the types its ship text is confirmed to; empty while open or ignored
   * @param loanerTypes the types its loaner texts are confirmed to, each once
   * @param shipTextOpen whether its ship text is still open
   * @param loanerTextOpen whether one of its loaner texts is still open
   */
  record Row(
      @NotNull LoanerMatrixRowText text,
      @NotNull @Unmodifiable Set<UUID> shipTypes,
      @NotNull @Unmodifiable Set<UUID> loanerTypes,
      boolean shipTextOpen,
      boolean loanerTextOpen) {

    /**
     * Copies the sets so the row stays immutable.
     *
     * @param text the row as the article writes it
     * @param shipTypes the types its ship text is confirmed to
     * @param loanerTypes the types its loaner texts are confirmed to
     * @param shipTextOpen whether its ship text is still open
     * @param loanerTextOpen whether one of its loaner texts is still open
     */
    Row {
      shipTypes = Set.copyOf(shipTypes);
      loanerTypes = Set.copyOf(loanerTypes);
    }

    /**
     * Lists the row's resolved pairs: each ship type its ship text maps to with each loaner type
     * its loaner texts map to.
     *
     * @return the pairs, each once
     */
    @NotNull
    Set<LoanerPair> pairs() {
      Set<LoanerPair> pairs = new LinkedHashSet<>();
      for (UUID shipType : shipTypes) {
        loanerTypes.forEach(loaner -> pairs.add(new LoanerPair(shipType, loaner)));
      }
      return pairs;
    }
  }
}
