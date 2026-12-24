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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What is stored of one of a member's loadouts, judged against the current Build (REQ-LXCH-003).
 *
 * @param id the loadout
 * @param shipId its ship or loaner, a {@code ship.id}
 * @param name its name, member free text
 * @param erkulUrl its link to a build on erkul.games, or {@code null}
 * @param buildVersion the Build its slots were last saved against, or {@code null}
 * @param counters its counters
 * @param activeSince when it was marked active, or {@code null} while it is not
 * @param dormant whether the ship's type carries no loadouts at present
 * @param paint its paint, or {@code null} for the factory one
 * @param entries the slots the member set, by path
 * @param assignments the weapon assignments the member set, by path
 * @param notes the mark of its private notes, or {@code null} for a caller without the right to
 *     them
 */
public record MemberLoadout(
    @NotNull UUID id,
    @NotNull UUID shipId,
    @NotNull String name,
    @Nullable String erkulUrl,
    @Nullable String buildVersion,
    @NotNull LoadoutCounters counters,
    @Nullable Instant activeSince,
    boolean dormant,
    @Nullable LoadoutPaintView paint,
    @NotNull @Unmodifiable List<LoadoutEntryView> entries,
    @NotNull @Unmodifiable List<SlotAssignmentDto> assignments,
    @Nullable NotesMark notes) {

  /**
   * Copies the lists.
   *
   * @param id the loadout
   * @param shipId its ship
   * @param name its name
   * @param erkulUrl its link
   * @param buildVersion the Build it was saved against
   * @param counters its counters
   * @param activeSince when it was marked active
   * @param dormant whether it is dormant
   * @param paint its paint
   * @param entries the slots the member set
   * @param assignments the weapon assignments
   * @param notes the mark of its notes
   */
  public MemberLoadout {
    entries = List.copyOf(entries);
    assignments = List.copyOf(assignments);
  }
}
