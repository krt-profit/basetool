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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Owns the journal states of the member's loadouts, of their ships' active marks and of the
 * installations' links, which an {@link ExchangeLoadoutUndo} sets back (REQ-LXCH-008). The private
 * notes and a share are in no state, so an undo brings neither back.
 */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutJournal {

  /** The field of a loadout's and a link's state that holds the loadout's name. */
  static final String NAME = "name";

  private static final String MARK_KEY = "/ship/";

  private final ObjectMapper objectMapper;

  /**
   * Builds the journal key of a ship's active mark.
   *
   * @param shipId the ship
   * @return the key, which no loadout has
   */
  static @NotNull String markKey(@NotNull UUID shipId) {
    return MARK_KEY + shipId;
  }

  /**
   * Reads the ship of an active mark's key.
   *
   * @param key a journal key
   * @return the ship, or {@code null} for the key of a loadout
   */
  static @Nullable UUID shipOfMark(@NotNull String key) {
    return key.startsWith(MARK_KEY) ? ExchangeIds.parse(key.substring(MARK_KEY.length())) : null;
  }

  /**
   * Reads the client's writes to one loadout or mark.
   *
   * @param group the journal entries, newest first
   * @return what they did, or {@code null} when a state the undo needs cannot be read
   */
  @Nullable
  Writes read(@NotNull List<ExchangeJournalEntry> group) {
    List<ExchangeJournalEntry> writes =
        group.stream()
            .filter(entry -> entry.getAction() != ExchangeJournalAction.LOADOUT_LINK)
            .toList();
    if (writes.isEmpty()) {
      return new Linked(group);
    }
    String first = writes.getLast().getBeforeState();
    String last = writes.getFirst().getAfterState();
    UUID marked = shipOfMark(group.getFirst().getEntityKey());
    if (marked != null) {
      Mark before = state(first, Mark.class);
      Mark after = state(last, Mark.class);
      return before == null || after == null ? null : new Marked(group, marked, before, after);
    }
    LoadoutState before = state(first, LoadoutState.class);
    LoadoutState after = state(last, LoadoutState.class);
    LoadoutState deleted =
        last == null ? state(writes.getFirst().getBeforeState(), LoadoutState.class) : null;
    LoadoutState known = after == null ? deleted : after;
    return known == null || (first != null && before == null)
        ? null
        : new Changed(group, known.shipId(), before, after, deleted);
  }

  /**
   * Reads the installation's id a link entry stores.
   *
   * @param entry a journal entry of a loadout
   * @return the link, or {@code null} for another write or one that cannot be read
   */
  @Nullable
  Link linkOf(@NotNull ExchangeJournalEntry entry) {
    return entry.getAction() == ExchangeJournalAction.LOADOUT_LINK
        ? state(entry.getAfterState(), Link.class)
        : null;
  }

  /**
   * Reads a state the journal stores.
   *
   * @param json the state, or {@code null}
   * @param type the state's type
   * @param <T> that type
   * @return the state, or {@code null} without one or when it cannot be read
   */
  private <T> @Nullable T state(@Nullable String json, @NotNull Class<T> type) {
    if (json == null) {
      return null;
    }
    try {
      return objectMapper.readValue(json, type);
    } catch (JacksonException _) {
      return null;
    }
  }

  /** The client's writes to one loadout or one ship's active mark. */
  sealed interface Writes {

    /**
     * Returns the journal entries.
     *
     * @return the entries, newest first
     */
    @NotNull
    List<ExchangeJournalEntry> group();
  }

  /**
   * A loadout the client only linked.
   *
   * @param group the journal entries, newest first
   */
  record Linked(@NotNull List<ExchangeJournalEntry> group) implements Writes {}

  /**
   * A loadout the client wrote.
   *
   * @param group the journal entries, newest first
   * @param shipId its ship
   * @param before the loadout before the first write, or {@code null} when the client created it
   * @param after the loadout after the last write, or {@code null} when the client deleted it
   * @param deleted the loadout as the client deleted it, or {@code null} when it did not
   */
  record Changed(
      @NotNull List<ExchangeJournalEntry> group,
      @NotNull UUID shipId,
      @Nullable LoadoutState before,
      @Nullable LoadoutState after,
      @Nullable LoadoutState deleted)
      implements Writes {}

  /**
   * An active mark the client moved.
   *
   * @param group the journal entries, newest first
   * @param shipId the ship
   * @param before the mark before the first write
   * @param after the mark after the last write
   */
  record Marked(
      @NotNull List<ExchangeJournalEntry> group,
      @NotNull UUID shipId,
      @NotNull Mark before,
      @NotNull Mark after)
      implements Writes {}

  /**
   * The journal state of an installation's link to a loadout.
   *
   * @param externalId the installation's id
   * @param name the loadout's name, which names the entry on the member's pages
   */
  record Link(@NotNull String externalId, @NotNull String name) {}

  /**
   * The journal state of a ship's active mark.
   *
   * @param loadoutId the active loadout, or {@code null} for none
   * @param activeVersion the counter of the mark
   */
  record Mark(@Nullable UUID loadoutId, long activeVersion) {

    /**
     * Captures a mark.
     *
     * @param active the mark
     * @return its state
     */
    static @NotNull Mark of(@NotNull ActiveLoadoutDto active) {
      return new Mark(active.loadoutId(), active.activeVersion());
    }
  }
}
