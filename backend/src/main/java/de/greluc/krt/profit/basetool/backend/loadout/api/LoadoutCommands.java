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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Every write of a member's loadouts, for the web and for other modules (REQ-LOADOUT-025). Each
 * write checks its limits and rules itself, joins the caller's transaction and records its {@code
 * LOADOUT} audit event.
 *
 * <p>A loadout, ship or entry the member does not have is a {@link
 * de.greluc.krt.profit.basetool.backend.kernel.NotFoundException}, a rule or limit that is broken a
 * {@link LoadoutRefusedException}, and a stale counter an {@link
 * org.springframework.orm.ObjectOptimisticLockingFailureException}. Each of them rolls the caller's
 * transaction back; {@link LoadoutBatch} is for a caller whose other writes are to stay.
 *
 * <p>A write may detach everything the persistence context of its caller holds.
 */
public interface LoadoutCommands {

  /**
   * Creates an empty loadout on one of the member's ships; it is not active.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the name and the optional Erkul link
   * @return the stored loadout
   */
  @NotNull
  LoadoutDto create(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCreateRequest request);

  /**
   * Creates a loadout with its slots, its paint and its weapon assignments on one of the member's
   * ships; it is not active. One refused slot refuses the whole loadout.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param draft the loadout
   * @return the stored loadout
   */
  @NotNull
  LoadoutDto createFilled(@NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutDraft draft);

  /**
   * Copies a loadout with everything it sets and its private notes onto the same ship under a new
   * name; the copy is not active.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout to copy
   * @param request the copy's name
   * @param access whether the answer tells of the notes
   * @return the stored copy, with the number of copied notes when the caller may know it
   */
  @NotNull
  LoadoutCopied copy(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutCopyRequest request,
      @NotNull NotesAccess access);

  /**
   * Changes a loadout's name and Erkul link behind their own counter.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the name, the link and the counter the caller last saw
   * @return the loadout as it is after the change
   */
  @NotNull
  LoadoutDto changeLabel(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutLabelRequest request);

  /**
   * Replaces what a loadout sets, behind the counter of slots and paint. Only new and changed
   * entries are judged.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request every slot the member sets, the paint and the counter the caller last saw
   * @return what the loadout sets after the save
   */
  @NotNull
  LoadoutEquipmentDto saveEquipment(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutEquipmentRequest request);

  /**
   * Changes single slots of a loadout, behind the counter of slots and paint. Everything the
   * request does not name stays as it is, stale entries included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the slots to set and to reset, the paint and the counter the caller last saw
   * @return what the loadout sets after the change
   */
  @NotNull
  LoadoutEquipmentDto changeSlots(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutSlotsRequest request);

  /**
   * Moves an entry with its note and everything below it to another slot, behind the counter of
   * slots and paint.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the two slots, the confirmation and the counter the caller last saw
   * @param access whether the answer tells of the notes
   * @return the loadout after the move, with the entries that stayed
   */
  @NotNull
  LoadoutMoveDto moveEntry(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutMoveRequest request,
      @NotNull NotesAccess access);

  /**
   * Marks a loadout of one of the member's ships active, or leaves none active, behind the ship's
   * counter of the mark.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the loadout to mark, or none, and the counter the caller last saw
   * @return the ship's mark after the write
   */
  @NotNull
  ActiveLoadoutDto changeActive(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull ActiveLoadoutRequest request);

  /**
   * Deletes a loadout with its notes, a dormant one included, whatever changed since the caller saw
   * it. For a member who confirmed the deletion of this loadout.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   */
  void delete(@NotNull UUID userId, @NotNull UUID loadoutId);

  /**
   * Deletes a loadout with its notes, a dormant one included, when neither its label nor its slots
   * and paint changed since the caller saw them.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param seen both counters the caller last saw
   */
  void deleteUnchanged(@NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutSeen seen);
}
