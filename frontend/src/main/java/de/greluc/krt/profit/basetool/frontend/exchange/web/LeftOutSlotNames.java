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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoResultDto.LeftOutItem;
import de.greluc.krt.profit.basetool.frontend.loadout.web.SlotTrailWording;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Names the slots of the parts an undo left out as the loadout page does (REQ-LOADOUT-019). */
@Component
@RequiredArgsConstructor
class LeftOutSlotNames {

  private final SlotTrailWording wording;

  /**
   * Puts the name of each left-out part's slot in the place of its path.
   *
   * @param result the undo's answer
   * @param locale the page's language
   * @return the answer with the names; a slot the ship no longer lists keeps its path
   */
  @NotNull
  ExchangeUndoResultDto worded(@NotNull ExchangeUndoResultDto result, @NotNull Locale locale) {
    return result.withLeftOut(result.leftOut().stream().map(item -> worded(item, locale)).toList());
  }

  private @NotNull LeftOutItem worded(@NotNull LeftOutItem item, @NotNull Locale locale) {
    return item.trail().isEmpty()
        ? item
        : new LeftOutItem(
            item.loadout(),
            wording.text(item.trail(), locale),
            item.part(),
            item.partDe(),
            List.of());
  }
}
