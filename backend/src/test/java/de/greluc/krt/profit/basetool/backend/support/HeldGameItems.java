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
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Stubs a mocked item repository as if no merge ran: every id is current and can be held. */
public final class HeldGameItems {

  private HeldGameItems() {}

  /**
   * Lets every item be held, and loads the held ones as the test stubs them for {@link
   * GameItemRepository#findById}.
   *
   * @param items the mocked repository
   */
  public static void in(@NotNull GameItemRepository items) {
    holdableIn(items);
    lenient()
        .when(items.findAllById(any()))
        .thenAnswer(call ->
            call.<Collection<UUID>>getArgument(0).stream()
                .map(items::findById)
                .flatMap(Optional::stream)
                .toList());
  }

  /**
   * Lets every item be held, for a test that stubs the loading itself.
   *
   * @param items the mocked repository
   */
  public static void holdableIn(@NotNull GameItemRepository items) {
    lenient()
        .when(items.holdAgainstMerge(any()))
        .thenAnswer(call -> List.copyOf(call.<Collection<UUID>>getArgument(0)));
  }
}
