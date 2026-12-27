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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidateDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartTable;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Arranges the parts a slot takes as the table of the part dialog (REQ-LOADOUT-028). */
@Component
@RequiredArgsConstructor
class PartTables {

  private final RowValues rowValues;

  /**
   * Arranges the parts. A value no part states has no column.
   *
   * @param candidates the parts in the order the catalogue offers them
   * @param locale the page's language
   * @return the table
   */
  @NotNull
  PartTable of(@NotNull List<LoadoutCandidateDto> candidates, @NotNull Locale locale) {
    List<PartTable.Row> rows =
        candidates.stream()
            .map(candidate ->
                new PartTable.Row(
                    candidate,
                    candidate.part().displayName(locale),
                    rowValues.ofPart(candidate.values(), locale).stream()
                        .collect(
                            Collectors.toMap(
                                RowValue::labelKey, Function.identity(), (first, _) -> first))))
            .toList();
    List<String> columns =
        RowValues.PART_LABELS.stream()
            .filter(label -> rows.stream().anyMatch(row -> row.value(label) != null))
            .toList();
    return new PartTable(columns, rows);
  }
}
