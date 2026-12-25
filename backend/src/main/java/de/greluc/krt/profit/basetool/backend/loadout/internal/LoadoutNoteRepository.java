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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the private notes on loadout slots (REQ-LOADOUT-009). */
@Repository
public interface LoadoutNoteRepository extends JpaRepository<LoadoutNote, UUID> {

  /**
   * Lists the notes of a loadout.
   *
   * @param loadoutId the loadout
   * @return its notes, by slot path
   */
  List<LoadoutNote> findByLoadoutIdOrderBySlotPath(UUID loadoutId);

  /**
   * Finds a note of a loadout.
   *
   * @param id the note
   * @param loadoutId the loadout
   * @return the note, if the loadout has it
   */
  Optional<LoadoutNote> findByIdAndLoadoutId(UUID id, UUID loadoutId);

  /**
   * Names the owners of some notes.
   *
   * @param ids the notes
   * @return each note with the {@code app_user.id} of the member whose ship it is about
   */
  @Query(
      """
      SELECT n.id AS noteId, s.owner.id AS ownerId FROM LoadoutNote n
        JOIN Loadout l ON l.id = n.loadoutId
        JOIN Ship s ON s.id = l.shipId
      WHERE n.id IN :ids
      """)
  List<NoteOwner> findOwners(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the counters of the notes of some loadouts, without a slot or text.
   *
   * @param loadoutIds the loadouts
   * @return the counters, by note
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.NoteVersion(
        n.loadoutId, n.id, n.version)
      FROM LoadoutNote n WHERE n.loadoutId IN :loadoutIds ORDER BY n.id
      """)
  List<NoteVersion> readVersionsOf(@Param("loadoutIds") Collection<UUID> loadoutIds);

  /**
   * Counts the notes on a member's loadouts.
   *
   * @param ownerId the member's {@code app_user.id}
   * @return the number of notes
   */
  @Query(
      """
      SELECT COUNT(n) FROM LoadoutNote n
        JOIN Loadout l ON l.id = n.loadoutId
        JOIN Ship s ON s.id = l.shipId
      WHERE s.owner.id = :ownerId
      """)
  long countOwnedBy(@Param("ownerId") UUID ownerId);

  /** A note and its owner. */
  interface NoteOwner {

    /**
     * Returns the note.
     *
     * @return the note's id
     */
    UUID getNoteId();

    /**
     * Returns the owner.
     *
     * @return the member's {@code app_user.id}
     */
    UUID getOwnerId();
  }
}
