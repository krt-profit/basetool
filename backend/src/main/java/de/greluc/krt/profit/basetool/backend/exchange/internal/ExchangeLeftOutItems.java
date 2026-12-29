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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotTrailReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotStep;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Lists for the member what their restored loadouts lost, with the slots down to each lost part
 * (REQ-LOADOUT-019). Callers hold a transaction.
 */
@Component
@RequiredArgsConstructor
class ExchangeLeftOutItems {

  private final LoadoutSlotTrailReader trailReader;

  /**
   * Lists the first {@link ExchangeUndoResultDto#MAX_LISTED} lost items.
   *
   * @param member the member
   * @param lost the items their loadouts lost
   * @return the entries in the same order
   */
  @NotNull
  @Unmodifiable
  List<ExchangeUndoResultDto.LeftOutItem> list(
      @NotNull UUID member, @NotNull List<LeftOutPart> lost) {
    List<LeftOutPart> listed = lost.stream().limit(ExchangeUndoResultDto.MAX_LISTED).toList();
    Map<UUID, Set<String>> paths =
        listed.stream()
            .filter(item -> item.slot() != null)
            .collect(
                Collectors.groupingBy(
                    LeftOutPart::loadoutId,
                    Collectors.mapping(LeftOutPart::slot, Collectors.toUnmodifiableSet())));
    Map<UUID, Map<String, List<SlotStep>>> trails = trailReader.of(member, paths);
    return listed.stream()
        .map(item -> ExchangeUndoResultDto.LeftOutItem.of(item, trailOf(item, trails)))
        .toList();
  }

  private static @NotNull List<SlotStep> trailOf(
      @NotNull LeftOutPart item, @NotNull Map<UUID, Map<String, List<SlotStep>>> trails) {
    return item.slot() == null
        ? List.of()
        : trails.getOrDefault(item.loadoutId(), Map.of()).getOrDefault(item.slot(), List.of());
  }
}
