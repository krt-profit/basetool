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
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one lookup a write uses to put a game item on an entry: it resolves the id like {@link
 * GameItemRepository#findById} and refuses an item that is not {@linkplain GameItem#isSelectable()
 * selectable}, one the P4K retired or an admin hid as not obtainable (REQ-P4K-013, REQ-P4K-048). An
 * item an entry newly names is held against a merge until the write's transaction ends. A write
 * waits for an item at most {@link LockWaitBound#MEMBER_WRITE}, so it is refused while its sender
 * still listens (REQ-DATA-034).
 */
@Component
@RequiredArgsConstructor
public class SelectableGameItems {

  private final GameItemRepository gameItemRepository;
  private final LockWaitBound waitBound;

  /**
   * Loads and holds the item a write sets on an entry. A merge under way is waited for, and the
   * item it kept is taken. Call it after the Profit hierarchy lock when the write takes that lock,
   * and once per write; a write that sets several items calls {@link #holdAll}.
   *
   * @param id the caller-supplied live or retained item id
   * @return the surviving item, always selectable
   * @throws NotFoundException when the id names no item
   * @throws RetiredGameItemException when the P4K swept the item, or an admin hid it through a
   *     review case or as not obtainable
   * @throws org.springframework.dao.PessimisticLockingFailureException when the bound ran out; the
   *     transaction can only roll back
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public GameItem require(@NotNull UUID id) {
    return requireHeld(holdAll(List.of(id)), id);
  }

  /**
   * Loads and holds the items a write sets on several entries, in one order for all writes. Call it
   * once, then take each entry's item with {@link #requireHeld}.
   *
   * @param ids the caller-supplied live or retained item ids
   * @return the surviving items by the ids they were asked for; an unknown id is absent
   * @throws org.springframework.dao.PessimisticLockingFailureException when the bound ran out; the
   *     transaction can only roll back
   */
  @NotNull
  @Unmodifiable
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, GameItem> holdAll(@NotNull Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    Map<UUID, GameItem> held = new HashMap<>();
    Runnable attempt = () -> holdMissing(ids, held);
    // A merge that ends during the first wait leaves the redirect the second attempt follows.
    waitBound.within(LockWaitBound.MEMBER_WRITE, attempt, attempt);
    return Map.copyOf(held);
  }

  /**
   * Takes the item of one entry from the held ones.
   *
   * @param held what {@link #holdAll} returned
   * @param id the id the entry names
   * @return the surviving item, always selectable
   * @throws NotFoundException when the id names no item
   * @throws RetiredGameItemException when the P4K swept the item, or an admin hid it through a
   *     review case or as not obtainable
   */
  @NotNull
  public GameItem requireHeld(@NotNull Map<UUID, GameItem> held, @NotNull UUID id) {
    return requireSelectable(
        Entities.require(Optional.ofNullable(held.get(id)), "Game item not found"));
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
   * Holds and loads the items the ids not held yet name now. An id that names none, or one a merge
   * retired during the wait, stays out.
   */
  private void holdMissing(@NotNull Collection<UUID> ids, @NotNull Map<UUID, GameItem> held) {
    List<UUID> missing = ids.stream().filter(id -> !held.containsKey(id)).toList();
    if (missing.isEmpty()) {
      return;
    }
    Map<UUID, UUID> redirects = gameItemRepository.findLocalIdRedirects(missing);
    List<UUID> current =
        missing.stream().map(id -> redirects.getOrDefault(id, id)).distinct().toList();
    Map<UUID, GameItem> loaded =
        gameItemRepository.findAllById(gameItemRepository.holdAgainstMerge(current)).stream()
            .collect(Collectors.toMap(GameItem::getId, Function.identity()));
    for (UUID id : missing) {
      GameItem item = loaded.get(redirects.getOrDefault(id, id));
      if (item != null) {
        held.put(id, item);
      }
    }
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
