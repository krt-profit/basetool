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

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An admin's change of a UEX location row's starmap link, with the state and the storage places the
 * confirmation showed (REQ-P4K-035, REQ-P4K-036, REQ-P4K-117).
 *
 * @param kind the row's table
 * @param rowId the row
 * @param action what the admin does
 * @param picked the object for {@link StarmapLinkAction#SET} as the admin saw it, else {@code null}
 * @param leftStoragePlace the row's storage place that {@code SET} leaves on its object, with that
 *     object's GUID, or {@code null} when the row leaves none
 * @param joinsStoragePlace whether the admin confirmed that the storage place of the picked object
 *     takes the row
 * @param expectedObjectId the link the admin saw, or {@code null}
 * @param expectedManual the manual flag the admin saw
 */
public record StarmapLinkChange(
    @NotNull StarmapPlaceKind kind,
    @NotNull UUID rowId,
    @NotNull StarmapLinkAction action,
    @Nullable SeenStarmapObject picked,
    @Nullable SeenStarmapObject leftStoragePlace,
    boolean joinsStoragePlace,
    @Nullable UUID expectedObjectId,
    boolean expectedManual) {

  /**
   * Refuses a {@code SET} without an object and a storage place that anything but {@code SET}
   * leaves.
   *
   * @throws BadRequestException when the change is incomplete or contradicts itself
   */
  public StarmapLinkChange {
    if (action == StarmapLinkAction.SET && picked == null) {
      throw new BadRequestException("A link names the starmap object and its P4K GUID.");
    }
    if (action != StarmapLinkAction.SET && leftStoragePlace != null) {
      throw new BadRequestException("Only a new link leaves a storage place behind.");
    }
  }

  /**
   * Returns the object the row links to after the change.
   *
   * @return the picked object, none for a cleared link, and the present one for a released link
   */
  @Nullable
  UUID targetId() {
    return switch (action) {
      case SET -> picked == null ? null : picked.id();
      case CLEAR -> null;
      case RELEASE -> expectedObjectId;
    };
  }

  /**
   * Returns the objects the admin saw and the change relies on.
   *
   * @return the picked object and the one of the storage place left behind, each when named
   */
  @NotNull
  @Unmodifiable
  List<SeenStarmapObject> seenObjects() {
    return Stream.of(Stream.ofNullable(picked), Stream.ofNullable(leftStoragePlace))
        .flatMap(object -> object)
        .toList();
  }
}
