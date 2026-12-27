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

package de.greluc.krt.profit.basetool.backend.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Stubs a mocked item repository as if no merge ran: every id is current and can be held. */
public final class HeldGameItems {

  private HeldGameItems() {}

  /**
   * Lets every id resolve to itself and every item be held.
   *
   * @param items the mocked repository
   */
  public static void in(@NotNull GameItemRepository items) {
    lenient()
        .when(items.resolveLocalIds(any()))
        .thenAnswer(call -> List.copyOf(call.<Collection<UUID>>getArgument(0)));
    lenient()
        .when(items.holdAgainstMerge(any()))
        .thenAnswer(call -> List.copyOf(call.<Collection<UUID>>getArgument(0)));
  }
}
