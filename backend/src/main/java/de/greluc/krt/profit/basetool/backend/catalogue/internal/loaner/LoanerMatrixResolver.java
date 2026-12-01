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

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Reads a kept revision through the current mappings of its texts (REQ-HANGAR-031): the applied
 * revision is always read this way, so a mapping edit takes effect at once.
 */
@Component
@RequiredArgsConstructor
class LoanerMatrixResolver {

  private final LoanerMatrixRowRepository rows;
  private final LoanerMatrixTextRepository texts;

  /**
   * Reads a revision's rows with the ship types their texts are confirmed to.
   *
   * @param revisionId the revision
   * @return the revision's reading; a text set to ignore or still open maps to no type
   */
  @NotNull
  ResolvedLoanerMatrix resolve(@NotNull UUID revisionId) {
    Map<LoanerTextKey, LoanerMatrixText> known =
        texts.findAllWithShipTypes().stream()
            .collect(Collectors.toMap(LoanerTextKey::of, Function.identity()));
    Set<LoanerTextKey> open = new HashSet<>();
    List<ResolvedLoanerMatrix.Row> resolved =
        rows.findByRevisionIdOrderByPosition(revisionId).stream()
            .map(row -> {
              LoanerMatrixRowText text = row.text();
              LoanerTextKey ship = new LoanerTextKey(LoanerTextKind.SHIP, text.shipText());
              Set<UUID> shipTypes = mapped(known, ship, open);
              Set<UUID> loanerTypes = new LinkedHashSet<>();
              boolean loanerTextOpen = false;
              for (String loaner : text.loanerTexts()) {
                LoanerTextKey key = new LoanerTextKey(LoanerTextKind.LOANER, loaner);
                loanerTypes.addAll(mapped(known, key, open));
                loanerTextOpen |= open.contains(key);
              }
              return new ResolvedLoanerMatrix.Row(
                  text, shipTypes, loanerTypes, open.contains(ship), loanerTextOpen);
            })
            .toList();
    return new ResolvedLoanerMatrix(resolved, open.size());
  }

  /**
   * Reads the ship types a text is confirmed to, noting it when it is open.
   *
   * @param known every registered text by key
   * @param key the text a row names
   * @param open the open texts found so far
   * @return the confirmed ship types, empty for an open or ignored text
   */
  private static @NotNull Set<UUID> mapped(
      @NotNull Map<LoanerTextKey, LoanerMatrixText> known,
      @NotNull LoanerTextKey key,
      @NotNull Set<LoanerTextKey> open) {
    LoanerMatrixText text = known.get(key);
    if (text == null || text.getResolution() == LoanerTextResolution.OPEN) {
      open.add(key);
      return Set.of();
    }
    return text.getShipTypeIds();
  }
}
