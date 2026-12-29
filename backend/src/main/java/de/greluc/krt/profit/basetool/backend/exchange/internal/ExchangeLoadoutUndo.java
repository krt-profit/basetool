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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeEntryRestorer.UndoScope;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Changed;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Link;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Marked;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Writes;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutWrites.FormerMark;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutWrites.ShipWrites;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMarkTrail.Step;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoShips.Recreated;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoShips.SetBack;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoShips.Withdrawn;
import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutFormer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestoration;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestorer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevision;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipLoadoutRevisions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Sets the loadouts and active marks of one undo back together, ship by ship, after the ships
 * themselves (REQ-LXCH-008): the loadouts the client created go first, then the others return in
 * the reverse order of the client's writes, and the mark comes last.
 */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutUndo {

  /** By loadout, its paint before its slots. */
  private static final Comparator<LeftOutPart> LISTED =
      Comparator.comparing(LeftOutPart::loadout)
          .thenComparing(LeftOutPart::loadoutId)
          .thenComparing(LeftOutPart::slot, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final ExchangeLoadoutJournal journal;
  private final ExchangeLoadoutLinks links;
  private final ExchangeLoadoutMarks loadoutMarks;
  private final LoadoutRestorer restorer;
  private final LoadoutBatch batch;
  private final ExchangeUndoMarks undoMarks;

  /**
   * Reads the client's writes to loadouts and marks, whose ships the undo locks before it restores
   * anything.
   *
   * @param loadouts the entries of each loadout and mark, newest first
   * @param ships the entries of each ship, newest first
   * @return the writes
   */
  @NotNull
  ExchangeLoadoutWrites read(
      @NotNull Collection<List<ExchangeJournalEntry>> loadouts,
      @NotNull Collection<List<ExchangeJournalEntry>> ships) {
    return ExchangeLoadoutWrites.read(journal, loadouts, ships);
  }

  /**
   * Holds the items of every loadout and stock entry the undo can bring back. Call it after the
   * Profit hierarchy's lock and before the undo writes a row.
   *
   * @param writes the client's writes
   * @param captured the loadouts captured with the ships the client deleted
   * @param stock the items of the stock entries
   */
  void holdItems(
      @NotNull ExchangeLoadoutWrites writes,
      @NotNull List<JsonNode> captured,
      @NotNull Set<UUID> stock) {
    restorer.holdItems(
        writes.byShip().values().stream()
            .flatMap(ship -> ship.loadoutsNewestFirst().stream())
            .map(Changed::before)
            .filter(Objects::nonNull)
            .toList(),
        captured,
        stock);
  }

  /**
   * Sets the loadouts and marks back once every ship of the undo is.
   *
   * @param scope the member, the client and the ships, each with what the undo did with it
   * @param writes the client's writes
   * @return how every loadout and mark ended and what the ones that came back lost
   */
  @NotNull
  Result restore(@NotNull UndoScope scope, @NotNull ExchangeLoadoutWrites writes) {
    return new Run(scope, undoMarks.of(scope.member(), writes.byShip().keySet()))
        .restoreAll(writes);
  }

  private static @NotNull String key(@NotNull Writes writes) {
    return writes.group().getFirst().getEntityKey();
  }

  private static @Nullable ExchangeUndoSkipReason reason(@NotNull LoadoutRestoration restoration) {
    return switch (restoration) {
      case RESTORED -> null;
      case PLACE_TAKEN -> ExchangeUndoSkipReason.CHANGED_AFTERWARDS;
      case GONE -> ExchangeUndoSkipReason.GONE;
    };
  }

  private static @Nullable ExchangeUndoSkipReason reason(@NotNull LoadoutAttempt<?> attempt) {
    return switch (attempt) {
      case LoadoutAttempt.Stored<?> _ -> null;
      case LoadoutAttempt.Stale<?> _ -> ExchangeUndoSkipReason.CHANGED_AFTERWARDS;
      case LoadoutAttempt.Missing<?> _, LoadoutAttempt.Refused<?> _ -> ExchangeUndoSkipReason.GONE;
    };
  }

  /**
   * Tells why something could not be taken away.
   *
   * @param attempt the write that takes it away
   * @return the reason, or {@code null} when it is gone, whoever took it
   */
  private static @Nullable ExchangeUndoSkipReason reasonToStay(@NotNull LoadoutAttempt<?> attempt) {
    return attempt instanceof LoadoutAttempt.Missing<?> ? null : reason(attempt);
  }

  /**
   * The ship that gets its loadouts back.
   *
   * @param shipId the ship
   * @param held its loadouts by the id the journal knows
   * @param activeVersion the counter of its mark before the undo, or {@code null} when there is
   *     none to compare
   * @param trail the moves of its mark that are nobody else's
   * @param setBack whether the undo set the ship itself back
   */
  private record Target(
      @NotNull UUID shipId,
      @NotNull Map<UUID, LoadoutRevision> held,
      @Nullable Long activeVersion,
      @NotNull ExchangeMarkTrail trail,
      boolean setBack) {

    /**
     * Tells whether someone else moved the mark after the client's last write to it.
     *
     * @param writes the client's writes, which moved the mark
     * @return whether the mark is somebody else's now
     */
    private boolean movedSince(@NotNull ShipWrites writes) {
      Long left = writes.lastActiveVersion();
      return activeVersion != null && (left == null || activeVersion != trail.follow(left));
    }

    /**
     * Tells whether the mark is as the delete of the active loadout left it.
     *
     * @param deleted the loadout as the client deleted it
     * @return whether nobody moved the mark since
     */
    private boolean isAsLeftBy(@NotNull LoadoutState deleted) {
      return activeVersion == null
          || activeVersion == trail.follow(deleted.counters().activeMark());
    }

    private static @NotNull Target of(@NotNull Recreated ship, @NotNull ExchangeMarkTrail trail) {
      List<RestoredLoadout> loadouts = ship.loadouts().identified();
      return new Target(
          ship.id(),
          loadouts.stream()
              .collect(
                  Collectors.toMap(
                      RestoredLoadout::formerId,
                      loadout ->
                          new LoadoutRevision(
                              loadout.id(),
                              loadout.labelVersion(),
                              loadout.equipmentVersion(),
                              Map.of()))),
          loadouts.isEmpty() ? null : loadouts.getFirst().activeVersion(),
          trail,
          true);
    }

    private static @NotNull Target of(
        @NotNull UUID shipId,
        @NotNull ShipLoadoutRevisions stored,
        @NotNull ExchangeMarkTrail trail,
        boolean setBack) {
      return new Target(
          shipId,
          stored.loadouts().stream()
              .collect(Collectors.toMap(LoadoutRevision::id, Function.identity())),
          stored.activeVersion(),
          trail,
          setBack);
    }
  }

  /**
   * How the loadouts of one undo ended.
   *
   * @param reasons the reason of every loadout and mark that was left alone, by its journal key;
   *     {@code null} for a restored one
   * @param leftOut the items the loadouts that came back lost, by loadout
   * @param marksFrom by ship the counter the first write found whose move of the mark was taken
   *     back
   * @param inactive the journal keys of the restored loadouts that were active when the client
   *     deleted them and are not active again, because someone else moved the mark since
   */
  record Result(
      @NotNull Map<String, ExchangeUndoSkipReason> reasons,
      @NotNull @Unmodifiable List<LeftOutPart> leftOut,
      @NotNull Map<UUID, Long> marksFrom,
      @NotNull Set<String> inactive) {}

  /** The loadouts of one undo while they are set back. */
  @RequiredArgsConstructor
  private final class Run {

    private final UndoScope scope;

    /** How earlier undos moved the marks, by ship. */
    private final Map<UUID, List<Step>> undone;

    private final Map<String, ExchangeUndoSkipReason> reasons = new HashMap<>();
    private final Map<UUID, Long> marksFrom = new HashMap<>();
    private final Set<String> inactive = new HashSet<>();
    private boolean restoredLoadouts;

    /** What each loadout that came back lost, by its id now. */
    private final Map<UUID, List<LeftOutPart>> leftOut = new HashMap<>();

    private @NotNull Result restoreAll(@NotNull ExchangeLoadoutWrites writes) {
      writes.unreadable().forEach(key -> reasons.put(key, ExchangeUndoSkipReason.GONE));
      writes.linked().forEach(linked -> decide(linked, null));
      for (Recreated ship : scope.ships().recreated()) {
        for (LeftOutPart part : ship.loadouts().leftOut()) {
          leftOut.computeIfAbsent(part.loadoutId(), _ -> new ArrayList<>()).add(part);
        }
      }
      writes.byShip().forEach(this::restoreShip);
      if (restoredLoadouts) {
        restorer.announceRestored(scope.member());
      }
      return new Result(
          reasons,
          leftOut.values().stream().flatMap(List::stream).sorted(LISTED).toList(),
          marksFrom,
          inactive);
    }

    private void restoreShip(@NotNull UUID shipId, @NotNull ShipWrites writes) {
      switch (scope.ships().outcomeOf(shipId)) {
        case Withdrawn _ -> withdraw(writes);
        case Recreated ship when ship.identified() ->
            restore(Target.of(ship, trailOf(shipId, writes)), writes);
        case Recreated _ -> leave(writes, ExchangeUndoSkipReason.CHANGED_AFTERWARDS);
        case SetBack _ -> restoreStanding(shipId, writes, true);
        case null -> restoreStanding(shipId, writes, false);
      }
    }

    private void restoreStanding(
        @NotNull UUID shipId, @NotNull ShipWrites writes, boolean setBack) {
      ShipLoadoutRevisions stored = scope.ships().storedOn(shipId);
      if (stored == null) {
        leave(writes, ExchangeUndoSkipReason.GONE);
      } else {
        restore(Target.of(shipId, stored, trailOf(shipId, writes), setBack), writes);
      }
    }

    private @NotNull ExchangeMarkTrail trailOf(@NotNull UUID shipId, @NotNull ShipWrites writes) {
      return writes.trail(undone.getOrDefault(shipId, List.of()));
    }

    /**
     * Decides the writes on a ship the client created and that is not there any more: what it added
     * is gone with the ship.
     *
     * @param writes the client's writes
     */
    private void withdraw(@NotNull ShipWrites writes) {
      for (Changed changed : writes.loadoutsNewestFirst()) {
        decide(changed, changed.before() == null ? null : ExchangeUndoSkipReason.GONE);
      }
      for (Marked marked : writes.marks()) {
        decide(marked, marked.before().loadoutId() == null ? null : ExchangeUndoSkipReason.GONE);
      }
    }

    private void leave(@NotNull ShipWrites writes, @NotNull ExchangeUndoSkipReason reason) {
      for (Changed changed : writes.loadoutsNewestFirst()) {
        if (changed.after() != null) {
          decide(changed, reason);
        } else {
          decide(changed, changed.before() == null ? null : ExchangeUndoSkipReason.GONE);
        }
      }
      writes.marks().forEach(marked -> decide(marked, reason));
    }

    private void restore(@NotNull Target target, @NotNull ShipWrites writes) {
      Map<UUID, UUID> now = new HashMap<>();
      target.held().forEach((former, held) -> now.put(former, held.id()));
      Map<UUID, Changed> returning = new HashMap<>();
      List<LoadoutFormer> formers = new ArrayList<>();
      Map<UUID, Long> returnedActive = new HashMap<>();
      for (Changed changed : writes.loadoutsNewestFirst()) {
        LoadoutState before = changed.before();
        LoadoutState after = changed.after();
        LoadoutState deleted = changed.deleted();
        LoadoutRevision held = after == null ? null : target.held().get(after.id());
        if (after != null && !changed.matches(held)) {
          decide(changed, ExchangeUndoSkipReason.CHANGED_AFTERWARDS);
        } else if (before != null) {
          returning.put(before.id(), changed);
          if (deleted == null) {
            formers.add(new LoadoutFormer(held == null ? null : held.id(), before));
          } else {
            Instant since = activeAgain(target, writes, deleted);
            formers.add(new LoadoutFormer(null, before.withActiveSince(since)));
            if (since != null) {
              returnedActive.put(before.id(), deleted.counters().activeMark());
            }
          }
        } else {
          decide(changed, held == null ? null : takeAway(held.id()));
        }
      }
      restorer
          .restore(scope.member(), target.shipId(), formers)
          .forEach((former, restored) -> {
            decide(Objects.requireNonNull(returning.get(former)), reason(restored.restoration()));
            if (restored.id() != null) {
              restoredLoadouts = true;
              now.put(former, restored.id());
              leftOut.put(restored.id(), restored.leftOut());
              if (returnedActive.containsKey(former)) {
                marksFrom.merge(target.shipId(), returnedActive.get(former), Math::min);
              }
            }
          });
      Changed released = writes.lastReleased();
      if (released != null
          && released.before() != null
          && now.containsKey(released.before().id())
          && markIsTheirs(target, writes, Objects.requireNonNull(released.deleted()))) {
        inactive.add(key(released));
      }
      restoreMark(target, writes, now);
    }

    /**
     * Tells whether a loadout the client deleted while it was active stays inactive because someone
     * else moved the mark since.
     *
     * @param target the ship
     * @param writes the client's writes
     * @param deleted the loadout as the client deleted it
     * @return whether the mark is somebody else's
     */
    private boolean markIsTheirs(
        @NotNull Target target, @NotNull ShipWrites writes, @NotNull LoadoutState deleted) {
      return (writes.formerMark(target.setBack()) == null || target.movedSince(writes))
          && !target.isAsLeftBy(deleted);
    }

    /**
     * Tells since when a deleted loadout is active once it returns: its delete decides, since the
     * member can have moved the mark after the client's first write to the loadout.
     *
     * @param target the ship
     * @param writes the client's writes
     * @param deleted the loadout as the client deleted it
     * @return the time of the mark, or {@code null} when the loadout returns inactive
     */
    private @Nullable Instant activeAgain(
        @NotNull Target target, @NotNull ShipWrites writes, @NotNull LoadoutState deleted) {
      FormerMark former = writes.formerMark(target.setBack());
      boolean active =
          (former == null || target.movedSince(writes))
              ? target.isAsLeftBy(deleted)
              : deleted.id().equals(former.loadoutId());
      return active ? deleted.activeSince() : null;
    }

    private @Nullable ExchangeUndoSkipReason takeAway(@NotNull UUID loadoutId) {
      if (scope.ships().isUsedByOthers(loadoutId)) {
        return ExchangeUndoSkipReason.CHANGED_AFTERWARDS;
      }
      ExchangeUndoSkipReason reason =
          reasonToStay(
              batch.attempt(commands -> {
                commands.delete(scope.member(), loadoutId);
                return loadoutId;
              }));
      if (reason == null) {
        leftOut.remove(loadoutId);
      }
      return reason;
    }

    /**
     * Sets the mark back to where it was before the client's first move of it.
     *
     * @param target the ship
     * @param writes the client's writes
     * @param now the ids of the ship's loadouts now, by the id the journal knows
     */
    private void restoreMark(
        @NotNull Target target, @NotNull ShipWrites writes, @NotNull Map<UUID, UUID> now) {
      FormerMark former = writes.formerMark(target.setBack());
      if (former == null) {
        return;
      }
      ExchangeUndoSkipReason reason =
          target.movedSince(writes)
              ? ExchangeUndoSkipReason.CHANGED_AFTERWARDS
              : markAgain(target.shipId(), former.loadoutId(), now);
      if (reason == null || reason.changedTheEntry()) {
        marksFrom.merge(target.shipId(), former.version(), Math::min);
      }
      writes.marks().forEach(marked -> decide(marked, reason));
    }

    /**
     * Marks the loadout that was active before, or leaves none active when there was none or it
     * does not exist any more.
     *
     * @param shipId the ship
     * @param former the loadout by the id the journal knows, or {@code null} for none
     * @param now the ids of the ship's loadouts now, by the id the journal knows
     * @return {@code null} when the mark is as before, else why not
     */
    private @Nullable ExchangeUndoSkipReason markAgain(
        @NotNull UUID shipId, @Nullable UUID former, @NotNull Map<UUID, UUID> now) {
      if (former != null) {
        LoadoutAttempt<ActiveLoadoutDto> marked =
            loadoutMarks.set(scope.member(), shipId, now.getOrDefault(former, former));
        if (!(marked instanceof LoadoutAttempt.Missing<?>)) {
          return reason(marked);
        }
      }
      ExchangeUndoSkipReason reason = reasonToStay(loadoutMarks.set(scope.member(), shipId, null));
      return reason == null && former != null ? ExchangeUndoSkipReason.ACTIVE_LOADOUT_GONE : reason;
    }

    /**
     * Notes how an entry ended and, when it was set back, takes back the links the client made to
     * the loadout. An id that pointed elsewhere before stays unlinked.
     *
     * @param writes the client's writes
     * @param reason why the entry was left alone, or {@code null} when it was set back
     */
    private void decide(@NotNull Writes writes, @Nullable ExchangeUndoSkipReason reason) {
      reasons.put(key(writes), reason);
      if (reason != null) {
        return;
      }
      for (ExchangeJournalEntry entry : writes.group()) {
        Link made = journal.linkOf(entry);
        if (made != null) {
          links.detach(
              new ExchangeCaller(scope.member(), scope.clientId(), entry.getInstallationKey()),
              made.externalId(),
              UUID.fromString(entry.getEntityKey()));
        }
      }
    }
  }
}
