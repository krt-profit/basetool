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

import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestoration;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestorer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Owns the journal states of the member's loadouts, of their ships' active marks and of the
 * installations' links, and sets them back (REQ-LXCH-008). The private notes and a share are in no
 * state, so an undo brings neither back.
 */
@Component
@RequiredArgsConstructor
public class ExchangeLoadoutJournal implements ExchangeEntryRestorer {

  /** The field of a loadout's and a link's state that holds the loadout's name. */
  static final String NAME = "name";

  /**
   * What the key of an active mark starts with. The slash sorts before every loadout id, so an undo
   * sets the marks back first, while a loadout the client created still holds one.
   */
  private static final String MARK_KEY = "/ship/";

  private final LoadoutStateReader states;
  private final LoadoutRestorer restorer;
  private final LoadoutBatch batch;
  private final ExchangeLoadoutLinks links;
  private final ShipCommands shipCommands;
  private final HeldShipRepository ships;
  private final ObjectMapper objectMapper;

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.LOADOUT;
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
   * Locks the ships whose loadouts an undo sets back, in ascending order of their ids, after the
   * member's loaner locks, which every write of a ship takes first.
   *
   * @param member the member
   * @param entries the client's writes to loadouts, at least one
   */
  void lockShips(@NotNull UUID member, @NotNull List<ExchangeJournalEntry> entries) {
    Set<UUID> shipIds = new HashSet<>();
    for (ExchangeJournalEntry entry : entries) {
      UUID marked = shipOfMark(entry.getEntityKey());
      LoadoutState state =
          marked != null || entry.getAction() == ExchangeJournalAction.LOADOUT_LINK
              ? null
              : read(eitherState(entry), LoadoutState.class);
      if (marked != null) {
        shipIds.add(marked);
      } else if (state != null) {
        shipIds.add(state.shipId());
      }
    }
    shipCommands.lockLoaners(member);
    ships.lockAllHeldByOrderById(shipIds, member);
  }

  /**
   * Sets a loadout or a ship's active mark back, then takes back the links the client made to it.
   *
   * @param scope the member, the client and the member's memberships
   * @param group the client's writes to the loadout or the mark, newest first
   * @return {@code null} when restored, {@code CHANGED_AFTERWARDS} when something else changed it
   *     or took its name or place, {@code GONE} when the ship or the loadout marked before is gone
   */
  @Override
  public @Nullable String restore(
      @NotNull UndoScope scope, @NotNull List<ExchangeJournalEntry> group) {
    UUID shipId = shipOfMark(group.getFirst().getEntityKey());
    if (shipId != null) {
      return restoreMark(scope.member(), shipId, group);
    }
    List<ExchangeJournalEntry> writes =
        group.stream()
            .filter(entry -> entry.getAction() != ExchangeJournalAction.LOADOUT_LINK)
            .toList();
    String reason = writes.isEmpty() ? null : restoreLoadout(scope.member(), writes);
    if (reason == null) {
      unlink(scope, group);
    }
    return reason;
  }

  private @Nullable String restoreLoadout(
      @NotNull UUID member, @NotNull List<ExchangeJournalEntry> writes) {
    ExchangeJournalEntry newest = writes.getFirst();
    LoadoutState before = read(writes.getLast().getBeforeState(), LoadoutState.class);
    LoadoutState after = read(newest.getAfterState(), LoadoutState.class);
    if (after == null) {
      return before == null ? null : reason(restorer.recreate(member, before));
    }
    LoadoutState current = states.of(member, List.of(after.id())).get(after.id());
    if (current == null || !sameParts(current.counters(), after.counters())) {
      return ExchangeUndoService.CHANGED_AFTERWARDS;
    }
    if (before != null) {
      return reason(restorer.putBack(member, before));
    }
    return reason(
        batch.attempt(commands -> {
          commands.delete(member, after.id());
          return after;
        }));
  }

  private @Nullable String restoreMark(
      @NotNull UUID member, @NotNull UUID shipId, @NotNull List<ExchangeJournalEntry> writes) {
    Mark before = read(writes.getLast().getBeforeState(), Mark.class);
    Mark after = read(writes.getFirst().getAfterState(), Mark.class);
    ActiveLoadoutDto current = states.activeOf(member, shipId);
    if (after == null || before == null || current.activeVersion() != after.activeVersion()) {
      return ExchangeUndoService.CHANGED_AFTERWARDS;
    }
    return reason(
        batch.attempt(commands ->
            commands.changeActive(
                member,
                shipId,
                new ActiveLoadoutRequest(before.loadoutId(), current.activeVersion()))));
  }

  /**
   * Takes back the links the client made in the span. An id that pointed elsewhere before stays
   * unlinked.
   *
   * @param scope the member and the client
   * @param group the client's writes to one loadout
   */
  private void unlink(@NotNull UndoScope scope, @NotNull List<ExchangeJournalEntry> group) {
    for (ExchangeJournalEntry entry : group) {
      Link made =
          entry.getAction() == ExchangeJournalAction.LOADOUT_LINK
              ? read(entry.getAfterState(), Link.class)
              : null;
      if (made != null) {
        links.detach(
            new ExchangeCaller(scope.member(), scope.clientId(), entry.getInstallationKey()),
            made.externalId(),
            UUID.fromString(entry.getEntityKey()));
      }
    }
  }

  /**
   * Whether label and slots are as a write left them. The active mark has a counter of its own and
   * an import's change of a status raises none.
   *
   * @param current the counters now
   * @param written the counters after the client's last write
   * @return {@code true} when nothing changed either part since
   */
  private static boolean sameParts(
      @NotNull LoadoutCounters current, @NotNull LoadoutCounters written) {
    return current.label() == written.label() && current.equipment() == written.equipment();
  }

  private static @Nullable String reason(@NotNull LoadoutRestoration restoration) {
    return switch (restoration) {
      case RESTORED -> null;
      case PLACE_TAKEN -> ExchangeUndoService.CHANGED_AFTERWARDS;
      case GONE -> ExchangeUndoService.GONE;
    };
  }

  private static @Nullable String reason(@NotNull LoadoutAttempt<?> attempt) {
    return switch (attempt) {
      case LoadoutAttempt.Stored<?> _ -> null;
      case LoadoutAttempt.Stale<?> _ -> ExchangeUndoService.CHANGED_AFTERWARDS;
      case LoadoutAttempt.Missing<?> _, LoadoutAttempt.Refused<?> _ -> ExchangeUndoService.GONE;
    };
  }

  private static @Nullable String eitherState(@NotNull ExchangeJournalEntry entry) {
    return entry.getAfterState() == null ? entry.getBeforeState() : entry.getAfterState();
  }

  /**
   * Reads a state the journal stores.
   *
   * @param json the state, or {@code null}
   * @param type the state's type
   * @param <T> that type
   * @return the state, or {@code null} without one or when it cannot be read
   */
  private <T> @Nullable T read(@Nullable String json, @NotNull Class<T> type) {
    if (json == null) {
      return null;
    }
    try {
      return objectMapper.readValue(json, type);
    } catch (JacksonException _) {
      return null;
    }
  }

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
