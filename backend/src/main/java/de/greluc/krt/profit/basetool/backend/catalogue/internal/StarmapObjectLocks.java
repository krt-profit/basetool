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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Locks the starmap objects an admin's write names and checks that they still are the objects of
 * the game the admin saw (REQ-P4K-117).
 */
@Component
@RequiredArgsConstructor
public class StarmapObjectLocks {

  private final StarmapObjectRepository objectRepository;

  /**
   * Locks one object until the transaction ends.
   *
   * @param seen the object as the admin saw it
   * @return the object
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when it does not exist
   * @throws BusinessConflictException when its id stands for another object of the game by now
   */
  @NotNull
  public StarmapObject lock(@NotNull SeenStarmapObject seen) {
    return lock(List.of(seen)).getFirst();
  }

  /**
   * Locks several objects, in the order of their ids, until the transaction ends.
   *
   * @param seen the objects as the admin saw them; never empty
   * @return the objects in the given order
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when one does not exist
   * @throws BusinessConflictException when an id stands for another object of the game by now
   */
  @NotNull
  @Unmodifiable
  public List<StarmapObject> lock(@NotNull List<SeenStarmapObject> seen) {
    return lock(seen, null);
  }

  /**
   * Locks the objects a link change names and the one its row links to so far, in the order of
   * their ids, until the transaction ends, so no storage place appears on one of them meanwhile.
   *
   * @param seen the objects as the admin saw them
   * @param linked the object the row links to so far, or {@code null}; one that is gone is skipped
   * @return the seen objects in the given order
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when a seen one does not
   *     exist
   * @throws BusinessConflictException when an id stands for another object of the game by now
   */
  @NotNull
  @Unmodifiable
  public List<StarmapObject> lock(@NotNull List<SeenStarmapObject> seen, @Nullable UUID linked) {
    List<UUID> ids =
        Stream.concat(seen.stream().map(SeenStarmapObject::id), Stream.ofNullable(linked))
            .distinct()
            .toList();
    if (ids.isEmpty()) {
      return List.of();
    }
    Map<UUID, StarmapObject> objects =
        objectRepository.lockByIdIn(ids).stream()
            .collect(Collectors.toMap(StarmapObject::getId, Function.identity()));
    return seen.stream().map(object -> requireUnchanged(object, objects)).toList();
  }

  /**
   * Picks a locked object and compares its GUID.
   *
   * @param seen the object as the admin saw it
   * @param objects the locked objects by id
   * @return the object
   */
  @NotNull
  private static StarmapObject requireUnchanged(
      @NotNull SeenStarmapObject seen, @NotNull Map<UUID, StarmapObject> objects) {
    StarmapObject object =
        Entities.require(Optional.ofNullable(objects.get(seen.id())), "Starmap object not found");
    if (!seen.guid().equals(object.getP4kUuid())) {
      throw new BusinessConflictException(
          "The starmap object stands for another object of the game since it was read.");
    }
    return object;
  }
}
