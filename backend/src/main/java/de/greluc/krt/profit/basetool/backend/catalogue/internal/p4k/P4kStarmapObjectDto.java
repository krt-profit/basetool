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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A starmap object of the catalogue, with the fields the import writes or links shops by. The name
 * and the description are game texts, so they never reach the change report (REQ-P4K-033).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the strictest origin of the GUID, the record name and the record path
 * @param name the localised name, a game text
 * @param nameGap why the record has no English name, {@code null} with one
 * @param type the name of the object's {@code StarMapObjectType}, with the stricter origin of the
 *     link and the type's name
 * @param parentGuid the GUID of the parent object
 * @param hideInStarmap the Record's flag
 * @param system the folder of the star system that places the object
 * @param position {@code [x, y, z]} in metres in the system's frame, with the strictest origin of
 *     the coordinates
 * @param entityName the name of the entity that places the object, e.g. {@code
 *     jumppoint_stanton_pyro}, which a shop's containers name; {@code null} when unplaced
 * @param travel what the catalogue states about quantum travel to and past the object
 * @param largestShipSizeCode the size code of the largest ship the object's jump gate admits, the
 *     absent value for an object without a joined jump configuration
 * @param profile the object's navigation icon, amenities, faction, jurisdiction, body radius and
 *     description
 * @param storage the player storage the game registers for the object, the absent value for none;
 *     only the reduced catalogue states it (REQ-P4K-083)
 * @param storageInventoryGuid the GUID of the object whose storage this one uses
 */
public record P4kStarmapObjectDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @Nullable P4kGap nameGap,
    @NotNull P4kSourced<String> type,
    @NotNull P4kSourced<String> parentGuid,
    @NotNull P4kSourced<Boolean> hideInStarmap,
    @NotNull P4kSourced<String> system,
    @NotNull P4kSourced<List<Double>> position,
    @Nullable String entityName,
    @NotNull P4kStarmapTravel travel,
    @NotNull P4kSourced<String> largestShipSizeCode,
    @NotNull P4kStarmapProfile profile,
    @NotNull P4kSourced<P4kStorageRegistration> storage,
    @NotNull P4kSourced<String> storageInventoryGuid)
    implements P4kRecord {

  /** The number of coordinates of a position. */
  public static final int AXES = 3;

  /**
   * Returns no name: the starmap name is a game text and stays out of every report row.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public String reportName() {
    return null;
  }

  /**
   * Whether the object may have an English name the catalogue does not give.
   *
   * @return {@code true} for a name it states and cannot read or whose text it lacks
   */
  public boolean isNameUnread() {
    return nameGap != null && nameGap.keepsStored() && P4kLocalisedText.enOf(name) == null;
  }

  /**
   * Parses {@link #parentGuid()}.
   *
   * @return the parent's GUID, or {@code null} when absent or not a UUID
   */
  @Nullable
  public UUID parsedParentGuid() {
    return P4kGuids.parse(parentGuid.value());
  }

  /**
   * Parses {@link #storageInventoryGuid()}.
   *
   * @return the GUID of the object whose storage this one uses, or {@code null} when absent or not
   *     a UUID
   */
  @Nullable
  public UUID parsedStorageInventoryGuid() {
    return P4kGuids.parse(storageInventoryGuid.value());
  }

  /**
   * Returns one coordinate of the position.
   *
   * @param axis {@code 0}, {@code 1} or {@code 2} for x, y and z
   * @return the coordinate, or the position's gap; a position of another number of axes cannot be
   *     read
   */
  @NotNull
  public P4kSourced<Double> coordinate(int axis) {
    return position.map(coordinates -> coordinates.size() == AXES ? coordinates.get(axis) : null);
  }
}
