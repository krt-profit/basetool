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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The seeding rule of items and ships (REQ-P4K-009): with "create new items and ships" ticked, an
 * unmatched record is created only when its {@code playability} is {@code player}; {@code ai} and
 * {@code mission} are only counted. A ship whose playability is {@code special}, {@code null} or
 * unknown goes to review; such an item goes to review only when a shop sells it or a blueprint
 * produces it, and is otherwise only counted. {@link P4kItemSeeding} creates such an item without a
 * review as well when it is a module a player ship takes.
 */
enum P4kSeeding {

  /** The record is created. */
  CREATE,

  /** The record is never created and only counted as unmatched. */
  COUNT_ONLY,

  /** The record's playability is unclear; it goes to review instead of being created. */
  REVIEW;

  /**
   * The rule for an item.
   *
   * @param playability the item's playability, {@code null} when absent or unknown
   * @param obtainable whether a shop of the catalogue sells the item or a blueprint produces it
   * @return the decision
   */
  @NotNull
  static P4kSeeding forItem(@Nullable P4kItemPlayability playability, boolean obtainable) {
    P4kSeeding unclear = obtainable ? REVIEW : COUNT_ONLY;
    return switch (playability) {
      case null -> unclear;
      case PLAYER -> CREATE;
      case MISSION -> COUNT_ONLY;
      case SPECIAL -> unclear;
    };
  }

  /**
   * Whether the catalogue tells who gets a record: a playability it leaves out tells that nobody is
   * known to, one nobody can read and one the Basetool does not know tell nothing (REQ-P4K-003).
   *
   * @param known the playabilities the Basetool knows
   * @param playability the record's playability
   * @param <E> the type of the known playabilities
   * @return {@code false} when the rule for the record rests on a value nobody knows
   */
  static <E extends Enum<E> & P4kClosedSet> boolean isTold(
      @NotNull Class<E> known, @NotNull P4kSourced<String> playability) {
    return !playability.keepsStored() && !P4kClosedSet.isUnknown(known, playability.value());
  }

  /**
   * The rule for a ship.
   *
   * @param playability the ship's playability, {@code null} when absent or unknown
   * @return the decision
   */
  @NotNull
  static P4kSeeding forShip(@Nullable P4kShipPlayability playability) {
    return switch (playability) {
      case null -> REVIEW;
      case PLAYER -> CREATE;
      case AI, MISSION -> COUNT_ONLY;
      case SPECIAL -> REVIEW;
    };
  }

  /**
   * Handles an unmatched record that this rule may not create: it reports the record unmatched and,
   * while creating is on, opens the review case of an unclear playability.
   *
   * @param kind the kind
   * @param record the record
   * @param guid the record's GUID, or {@code null}
   * @param context the run
   */
  void notCreated(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @Nullable UUID guid,
      @NotNull P4kImportContext context) {
    if (this == REVIEW && guid != null && context.isCreateItemsAndShips()) {
      context.getReport().review(kind, record, guid, P4kReviewReason.UNCLEAR_PLAYABILITY, null);
    }
    context.getReport().unmatched(kind, record);
  }
}
