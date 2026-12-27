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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one lookup a write uses to put a game item on an entry: it resolves the id like {@link
 * GameItemRepository#findById} and refuses an item that is not {@linkplain GameItem#isSelectable()
 * selectable}, one the P4K retired or an admin hid as not obtainable (REQ-P4K-013, REQ-P4K-048). An
 * item an entry newly names is held against a merge until the write's transaction ends
 * (REQ-DATA-034).
 */
@Component
@RequiredArgsConstructor
public class SelectableGameItems {

  private final GameItemRepository gameItemRepository;

  /**
   * Loads and holds the item a write sets on an entry. A merge under way is waited for, and the
   * item it kept is taken. Call it after the Profit hierarchy lock when the write takes that lock.
   *
   * @param id the caller-supplied live or retained item id
   * @return the surviving item, always selectable
   * @throws NotFoundException when the id names no item
   * @throws RetiredGameItemException when the P4K swept the item, or an admin hid it through a
   *     review case or as not obtainable
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public GameItem require(@NotNull UUID id) {
    // A merge that ends during the first wait leaves the redirect the second attempt follows.
    return requireSelectable(Entities.require(held(id).or(() -> held(id)), "Game item not found"));
  }

  /**
   * Holds the items a write sets on several entries, in one order for all writes. Call it before
   * the first {@link #require}.
   *
   * @param ids the caller-supplied live or retained item ids; an unknown one is passed over
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void holdAll(@NotNull Collection<UUID> ids) {
    if (!ids.isEmpty()) {
      gameItemRepository.holdAgainstMerge(gameItemRepository.resolveLocalIds(ids));
    }
  }

  /**
   * Loads an item a write asks about without naming it on an entry; it is not held.
   *
   * @param id the caller-supplied live or retained item id
   * @return the surviving item, always selectable
   * @throws NotFoundException when the id names no item
   * @throws RetiredGameItemException when the P4K swept the item, or an admin hid it through a
   *     review case or as not obtainable
   */
  @NotNull
  public GameItem lookUp(@NotNull UUID id) {
    return requireSelectable(
        Entities.require(gameItemRepository.findById(id), "Game item not found"));
  }

  /**
   * Holds the item an id names now and loads it.
   *
   * @param id the live or retained item id
   * @return the held item, or empty when the id names none or a merge just retired it
   */
  @NotNull
  private Optional<GameItem> held(@NotNull UUID id) {
    UUID current = gameItemRepository.resolveLocalIds(List.of(id)).getFirst();
    return gameItemRepository.holdAgainstMerge(List.of(current)).isEmpty()
        ? Optional.empty()
        : gameItemRepository.findById(current);
  }

  /**
   * Refuses an item an entry is about to keep or take when it is not selectable.
   *
   * @param item the item already loaded
   * @return {@code item}
   * @throws RetiredGameItemException when the P4K swept the item, or an admin hid it through a
   *     review case or as not obtainable
   */
  @NotNull
  @Contract("_ -> param1")
  public GameItem requireSelectable(@NotNull GameItem item) {
    if (!item.isSelectable()) {
      throw new RetiredGameItemException(item.getId());
    }
    return item;
  }
}
