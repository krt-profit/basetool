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

import java.util.Collection;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/**
 * Runs several writes in one transaction of the caller, of which a refused one leaves the others in
 * place (REQ-LOADOUT-025). The rules are those of {@link LoadoutCommands} and {@link
 * LoadoutNoteCommands}, checked with the ship locked and before anything is written.
 *
 * <p>The caller owns the transaction; without one an attempt fails. A caller that only wants to
 * know the outcome rolls it back. The locks of an attempt are kept until that transaction ends, so
 * a caller that writes several ships locks them in ascending order of their ids and then holds
 * their marks and the items it names ({@link #hold}), all before the first attempt.
 *
 * <p>An attempt may write the caller's pending changes to the database and detach everything the
 * persistence context holds: read an entity again after it instead of keeping it across attempts.
 */
public interface LoadoutBatch {

  /**
   * Locks the active marks of some ships until the transaction ends, in ascending order of the
   * ships' ids. A patch change's reset takes the marks in that order without their ships
   * (REQ-LOADOUT-023).
   *
   * @param shipIds the ships, locked by the caller
   */
  void holdMarks(@NotNull Collection<UUID> shipIds);

  /**
   * Locks the active marks of some ships like {@link #holdMarks} and then holds the items several
   * attempts name against a merge, all in one pass by id as a merge takes them (REQ-LOADOUT-020).
   * An item that no longer exists is passed over. It waits at most 1.5 s for the marks and the
   * items together, because the caller holds the member's ships meanwhile; a statement that meets
   * several held rows may wait that long for each.
   *
   * @param shipIds the ships, locked by the caller
   * @param itemIds the items
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     held a mark or an item past the bound; the transaction can only roll back
   */
  void hold(@NotNull Collection<UUID> shipIds, @NotNull Collection<UUID> itemIds);

  /**
   * Attempts one write of a loadout.
   *
   * @param write calls one write of the given commands
   * @param <T> what the write answers with
   * @return the outcome
   */
  <T> @NotNull LoadoutAttempt<T> attempt(@NotNull Function<LoadoutCommands, T> write);

  /**
   * Attempts one write of a private note, for a caller with the right to the notes.
   *
   * @param write calls one write of the given commands
   * @param <T> what the write answers with
   * @return the outcome
   */
  <T> @NotNull LoadoutAttempt<T> attemptNote(@NotNull Function<LoadoutNoteCommands, T> write);
}
