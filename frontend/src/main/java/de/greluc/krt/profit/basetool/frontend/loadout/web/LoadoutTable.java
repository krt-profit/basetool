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

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutRow;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Arranges the resolved slots of a loadout as the groups and rows of the slot table
 * (REQ-LOADOUT-028, REQ-LOADOUT-031).
 */
@Component
@RequiredArgsConstructor
class LoadoutTable {

  /** The fewest equal neighbours that form one row. */
  private static final int MIN_RUN = 3;

  private final SlotNames names;

  /**
   * Arranges the slots. A slot below another one stands in the group of its topmost slot.
   *
   * @param slots the listed slots in game order, each before the ones below it
   * @param values the key values by slot path
   * @param noted the paths of the slots with a note, which stand alone
   * @param locale the page's language
   * @return the groups that have a slot, in the order of the table
   */
  @NotNull
  @Unmodifiable
  List<LoadoutBand> bands(
      @NotNull List<ResolvedSlotDto> slots,
      @NotNull Map<String, List<RowValue>> values,
      @NotNull Set<String> noted,
      @NotNull Locale locale) {
    List<Placed> placed = place(slots, values, noted, locale);
    Map<LoadoutSlotGroup, List<LoadoutRow>> rows = new EnumMap<>(LoadoutSlotGroup.class);
    int from = 0;
    while (from < placed.size()) {
      int to = endOfRun(placed, from);
      List<Placed> run = placed.subList(from, to);
      Placed first = run.getFirst();
      rows.computeIfAbsent(first.group(), _ -> new ArrayList<>())
          .add(run.size() < MIN_RUN ? first.row() : asOneRow(run));
      from = run.size() < MIN_RUN ? from + 1 : to;
    }
    return rows.entrySet().stream()
        .map(band -> new LoadoutBand(band.getKey(), band.getValue()))
        .toList();
  }

  private @NotNull List<Placed> place(
      @NotNull List<ResolvedSlotDto> slots,
      @NotNull Map<String, List<RowValue>> values,
      @NotNull Set<String> noted,
      @NotNull Locale locale) {
    Set<String> parents = new HashSet<>();
    slots.stream().map(ResolvedSlotDto::parentPath).filter(Objects::nonNull).forEach(parents::add);
    Map<String, Placed> byPath = new HashMap<>();
    List<Placed> placed = new ArrayList<>();
    for (ResolvedSlotDto slot : slots) {
      Placed above = slot.parentPath() == null ? null : byPath.get(slot.parentPath());
      SlotNames.Wording name = names.of(slot, locale);
      Placed here =
          new Placed(
              new LoadoutRow(
                  name.text(),
                  above == null ? 0 : above.row().depth() + 1,
                  slot,
                  values.getOrDefault(slot.path(), List.of()),
                  List.of()),
              name,
              above == null ? slot.group() : above.group(),
              !parents.contains(slot.path()) && !noted.contains(slot.path()) && !marked(slot));
      byPath.putIfAbsent(slot.path(), here);
      placed.add(here);
    }
    return placed;
  }

  private static int endOfRun(@NotNull List<Placed> placed, int from) {
    Placed first = placed.get(from);
    int to = from + 1;
    while (first.joins() && to < placed.size() && first.equalTo(placed.get(to))) {
      to++;
    }
    return to;
  }

  private static @NotNull LoadoutRow asOneRow(@NotNull List<Placed> run) {
    Placed first = run.getFirst();
    Placed last = run.getLast();
    boolean oneName = run.stream().allMatch(it -> it.name().words().equals(first.name().words()));
    String name =
        oneName
            ? first.name().text() + "–" + last.name().number()
            : first.name().text() + " – " + last.name().text();
    return new LoadoutRow(
        name,
        first.row().depth(),
        first.row().slot(),
        first.row().values(),
        run.stream().map(Placed::row).toList());
  }

  /**
   * Tells whether a slot carries a mark of its own, so it stands alone.
   *
   * @param slot the slot
   * @return {@code true} for an assignment, a shared path or an entry that needs a look
   */
  private static boolean marked(@NotNull ResolvedSlotDto slot) {
    ResolvedEntryDto entry = slot.entry();
    return slot.weaponAssignment() != null
        || slot.pathShared()
        || (entry != null
            && (entry.stale()
                || entry.blueprintGone()
                || entry.verdict() == LoadoutFitVerdict.UNVERIFIED
                || entry.qualities().stream().anyMatch(ResolvedQualityDto::stale)));
  }

  /**
   * A slot with its place in the table.
   *
   * @param row the row it forms alone
   * @param name its name
   * @param group the group of its topmost slot
   * @param joins whether it may be part of a run
   */
  private record Placed(
      @NotNull LoadoutRow row,
      @NotNull SlotNames.Wording name,
      @NotNull LoadoutSlotGroup group,
      boolean joins) {

    private boolean equalTo(@NotNull Placed other) {
      ResolvedSlotDto one = row.slot();
      ResolvedSlotDto two = other.row.slot();
      return other.joins
          && Objects.equals(one.parentPath(), two.parentPath())
          && one.name().kind() == two.name().kind()
          && Objects.equals(one.minSize(), two.minSize())
          && Objects.equals(one.maxSize(), two.maxSize())
          && one.fixed() == two.fixed()
          && one.unknownPart() == two.unknownPart()
          && one.origin() == two.origin()
          && Objects.equals(one.part(), two.part())
          && Objects.equals(one.entry(), two.entry());
    }
  }
}
