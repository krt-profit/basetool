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

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.OptBoolean;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevision;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

/**
 * Owns the journal states of the member's loadouts, of their ships' active marks and of the
 * installations' links, which an {@link ExchangeLoadoutUndo} sets back (REQ-LXCH-008). The text of
 * a private note and a share are in no state, so an undo brings neither back.
 */
@Component
class ExchangeLoadoutJournal {

  /** The field of a loadout's and a link's state that holds the loadout's name. */
  static final String NAME = "name";

  /** The field of a ship's state that holds the {@link Mark} its retype cleared. */
  static final String ACTIVE = "active";

  private static final String MARK_KEY = "/ship/";

  private final ObjectMapper states;

  ExchangeLoadoutJournal(@NotNull ObjectMapper objectMapper) {
    // Zero is a valid initial version and must never stand in for an absent counter.
    states =
        objectMapper
            .rebuild()
            .addMixIn(LoadoutCounters.class, RequiredCounters.class)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();
  }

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
    LoadoutState before = loadout(first);
    LoadoutState after = loadout(last);
    LoadoutState deleted = last == null ? loadout(writes.getFirst().getBeforeState()) : null;
    LoadoutState known = after == null ? deleted : after;
    if (known == null || (first != null && before == null)) {
      return null;
    }
    Continuity edits =
        after == null
            ? Continuity.UNBROKEN
            : continuity(
                writes,
                this::counters,
                (left, found) ->
                    left.label() == found.label() && left.equipment() == found.equipment());
    return edits == Continuity.UNREADABLE
        ? null
        : new Changed(
            group, known.shipId(), before, after, deleted, edits == Continuity.INTERRUPTED);
  }

  private @Nullable LoadoutState loadout(@Nullable String json) {
    LoadoutState state = state(json, LoadoutState.class);
    return state == null || state.counters() == null ? null : state;
  }

  private @Nullable LoadoutCounters counters(@Nullable String json) {
    Revision revision = state(json, Revision.class);
    return revision == null ? null : revision.counters();
  }

  /**
   * Reads the active mark a retype of a ship cleared.
   *
   * @param entry a journal entry of a ship
   * @return the move of the mark, or {@code null} for a write that cleared none
   */
  @Nullable
  MarkMove clearedBy(@NotNull ExchangeJournalEntry entry) {
    if (entry.getAction() != ExchangeJournalAction.SHIP_UPSERT) {
      return null;
    }
    ShipMark before = state(entry.getBeforeState(), ShipMark.class);
    ShipMark after = state(entry.getAfterState(), ShipMark.class);
    return before == null || before.active() == null || after == null || after.active() == null
        ? null
        : new MarkMove(entry.getSeq(), entry.getSeq(), before.active(), after.active());
  }

  /**
   * Tells whether a loadout is the client's own: it created the loadout, and nobody else changed it
   * since.
   *
   * @param group the client's journal entries of the loadout, newest first; none for no write
   * @param stored the loadout as it is now
   * @return whether it is; its notes are not looked at
   */
  boolean isOwnLoadout(@NotNull List<ExchangeJournalEntry> group, @NotNull LoadoutRevision stored) {
    return !group.isEmpty()
        && read(group) instanceof Changed changed
        && changed.before() == null
        && changed.matches(stored);
  }

  /**
   * Tells whether a note is the client's own: it wrote the note first, and nobody else changed it
   * since.
   *
   * @param group the client's journal entries of the note, newest first; none for no write
   * @param version the note's counter now
   * @return whether it is
   */
  boolean isOwnNote(@NotNull List<ExchangeJournalEntry> group, long version) {
    if (group.isEmpty() || group.getLast().getBeforeState() != null) {
      return false;
    }
    Note last = state(group.getFirst().getAfterState(), Note.class);
    return last != null
        && last.version() == version
        && continuity(
                group,
                json -> state(json, Note.class),
                (left, found) -> left.version() == found.version())
            == Continuity.UNBROKEN;
  }

  /** Whether each write found the counters the preceding write left. */
  private enum Continuity {
    UNBROKEN,
    INTERRUPTED,
    UNREADABLE
  }

  private static <T> @NotNull Continuity continuity(
      @NotNull List<ExchangeJournalEntry> writes,
      @NotNull Function<@Nullable String, @Nullable T> read,
      @NotNull BiPredicate<T, T> same) {
    for (int i = 1; i < writes.size(); i++) {
      T left = read.apply(writes.get(i).getAfterState());
      T found = read.apply(writes.get(i - 1).getBeforeState());
      if (left == null || found == null) {
        return Continuity.UNREADABLE;
      }
      if (!same.test(left, found)) {
        return Continuity.INTERRUPTED;
      }
    }
    return Continuity.UNBROKEN;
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
      return states.readValue(json, type);
    } catch (JacksonException _) {
      return null;
    }
  }

  /** Requires every counter when Jackson reads a loadout or its revision from the journal. */
  private record RequiredCounters(
      @JsonProperty(isRequired = OptBoolean.TRUE) long label,
      @JsonProperty(isRequired = OptBoolean.TRUE) long equipment,
      @JsonProperty(isRequired = OptBoolean.TRUE) long activeMark) {}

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
   * The part of an intermediate loadout state needed to compare consecutive writes.
   *
   * @param counters the counters, or {@code null} if missing
   */
  private record Revision(@Nullable LoadoutCounters counters) {}

  /**
   * A loadout the client wrote.
   *
   * @param group the journal entries, newest first
   * @param shipId its ship
   * @param before the loadout before the first write, or {@code null} when the client created it
   * @param after the loadout after the last write, or {@code null} when the client deleted it
   * @param deleted the loadout as the client deleted it, or {@code null} when it did not
   * @param interleaved whether another write changed a retained loadout between the client's writes
   */
  record Changed(
      @NotNull List<ExchangeJournalEntry> group,
      @NotNull UUID shipId,
      @Nullable LoadoutState before,
      @Nullable LoadoutState after,
      @Nullable LoadoutState deleted,
      boolean interleaved)
      implements Writes {

    /**
     * Checks the retained loadout from the client's first write through its stored revision.
     *
     * @param stored the loadout now, or {@code null} when gone
     * @return whether the client's writes alone account for its label and equipment
     */
    boolean matches(@Nullable LoadoutRevision stored) {
      return !interleaved && after != null && stored != null && stored.isAt(after.counters());
    }

    /**
     * Tells the place of the client's last write, a link aside.
     *
     * @return the place in the journal
     */
    long lastWrite() {
      return group.stream()
          .filter(entry -> entry.getAction() != ExchangeJournalAction.LOADOUT_LINK)
          .findFirst()
          .orElseThrow()
          .getSeq();
    }
  }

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
      implements Writes {

    /**
     * Returns the move of the mark without its entries.
     *
     * @return the move
     */
    @NotNull
    MarkMove move() {
      return new MarkMove(group.getLast().getSeq(), group.getFirst().getSeq(), before, after);
    }
  }

  /**
   * A move of a ship's active mark by the client.
   *
   * @param first the place of its first write in the journal
   * @param last the place of its last write
   * @param before the mark before the first write
   * @param after the mark after the last write
   */
  record MarkMove(long first, long last, @NotNull Mark before, @NotNull Mark after) {}

  /**
   * The journal state of an installation's link to a loadout.
   *
   * @param externalId the installation's id
   * @param name the loadout's name, which names the entry on the member's pages
   */
  record Link(@NotNull String externalId, @NotNull String name) {}

  /**
   * The journal state of a private note, which does not hold its text.
   *
   * @param loadoutId the loadout
   * @param name the loadout's name, which names the entry on the member's pages
   * @param version the note's counter
   */
  record Note(
      @NotNull UUID loadoutId,
      @NotNull String name,
      @JsonProperty(isRequired = OptBoolean.TRUE) long version) {}

  /**
   * The part of a ship's journal state that tells its active mark.
   *
   * @param active the mark, or {@code null} for a write that cleared none
   */
  record ShipMark(@Nullable Mark active) {}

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
