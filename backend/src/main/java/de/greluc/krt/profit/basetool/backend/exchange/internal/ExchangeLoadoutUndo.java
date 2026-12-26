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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeEntryRestorer.RecreatedShip;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeEntryRestorer.UndoScope;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Changed;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Link;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Linked;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Marked;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Writes;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadout;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutFormer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestoration;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestorer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Sets the loadouts and active marks of one undo back together, ship by ship (REQ-LXCH-008): the
 * loadouts the client created go first, then the others return in the reverse order of the client's
 * writes, and the mark comes last. The loadouts of a deleted ship wait until the undo has stored
 * the ship again.
 */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutUndo {

  private static final Comparator<ExchangeJournalEntry> WRITTEN =
      Comparator.comparingLong(ExchangeJournalEntry::getTx)
          .thenComparingLong(ExchangeJournalEntry::getSeq);

  /** By loadout, its paint before its slots. */
  private static final Comparator<LeftOutPart> LISTED =
      Comparator.comparing(LeftOutPart::loadout)
          .thenComparing(LeftOutPart::loadoutId)
          .thenComparing(LeftOutPart::slot, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final ExchangeLoadoutJournal journal;
  private final ExchangeLoadoutLinks links;
  private final LoadoutStateReader states;
  private final LoadoutRestorer restorer;
  private final LoadoutBatch batch;
  private final ShipCommands shipCommands;
  private final HeldShipRepository ships;

  /**
   * Locks the ships, in ascending order of their ids after the member's loaner locks, and sets back
   * the loadouts of those the member still has.
   *
   * @param scope the member and the client
   * @param groups the client's writes to each loadout and mark, newest first
   * @return the run, which {@link Run#finish} completes
   */
  @NotNull
  Run start(@NotNull UndoScope scope, @NotNull Collection<List<ExchangeJournalEntry>> groups) {
    Run run = new Run(scope);
    if (groups.isEmpty()) {
      return run;
    }
    groups.forEach(run::add);
    shipCommands.lockLoaners(scope.member());
    List<UUID> standing =
        ships.lockAllHeldByOrderById(run.waiting.keySet(), scope.member()).stream()
            .map(Ship::getId)
            .toList();
    Map<UUID, Held> held = held(scope.member(), run, standing);
    for (UUID shipId : standing) {
      ShipWrites writes = Objects.requireNonNull(run.waiting.remove(shipId));
      Long activeVersion =
          writes.marks.isEmpty() ? null : states.activeOf(scope.member(), shipId).activeVersion();
      run.restore(new Target(shipId, held, activeVersion), writes);
    }
    return run;
  }

  private @NotNull Map<UUID, Held> held(
      @NotNull UUID member, @NotNull Run run, @NotNull List<UUID> standing) {
    Map<UUID, Held> held = new HashMap<>();
    standing.stream()
        .flatMap(shipId -> Objects.requireNonNull(run.waiting.get(shipId)).loadouts.stream())
        .map(Changed::after)
        .filter(Objects::nonNull)
        .map(LoadoutState::id)
        .gather(Gatherers.windowFixed(MemberLoadoutReader.MAX_LOADOUTS))
        .forEach(ids ->
            states
                .of(member, ids)
                .forEach((id, state) ->
                    held.put(
                        id, new Held(id, state.counters().label(), state.counters().equipment()))));
    return held;
  }

  private static @NotNull String key(@NotNull Writes writes) {
    return writes.group().getFirst().getEntityKey();
  }

  private static @NotNull ExchangeJournalEntry newest(@NotNull Writes writes) {
    return writes.group().stream()
        .filter(entry -> entry.getAction() != ExchangeJournalAction.LOADOUT_LINK)
        .findFirst()
        .orElseThrow();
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

  /**
   * A loadout as it is stored now.
   *
   * @param id its id now
   * @param label the counter of name and link the client's last write is compared with
   * @param equipment the counter of slots, paint and assignments, compared likewise
   */
  private record Held(@NotNull UUID id, long label, long equipment) {

    private boolean isAsWritten(@NotNull LoadoutState written) {
      return label == written.counters().label() && equipment == written.counters().equipment();
    }
  }

  /**
   * The ship that gets its loadouts back.
   *
   * @param shipId the ship
   * @param held its loadouts by the id the journal knows
   * @param activeVersion the counter of its mark, or {@code null} when there is none to compare
   */
  private record Target(
      @NotNull UUID shipId, @NotNull Map<UUID, Held> held, @Nullable Long activeVersion) {}

  /** The client's writes to the loadouts and the mark of one ship. */
  private static final class ShipWrites {

    /** The writes to its loadouts. */
    private final List<Changed> loadouts = new ArrayList<>();

    /** The writes to its mark, at most one element. */
    private final List<Marked> marks = new ArrayList<>();

    /**
     * Tells the counter the client left the mark at: a delete of the active loadout raises it.
     *
     * @param mark the writes to the mark
     * @return the counter after the client's last write
     */
    private long lastActiveVersion(@NotNull Marked mark) {
      ExchangeJournalEntry marked = newest(mark);
      long releases =
          loadouts.stream()
              .filter(
                  loadout -> loadout.deleted() != null && loadout.deleted().activeSince() != null)
              .filter(loadout -> WRITTEN.compare(newest(loadout), marked) > 0)
              .count();
      return mark.after().activeVersion() + releases;
    }
  }

  /**
   * How the loadouts of one undo ended.
   *
   * @param reasons the reason of every loadout and mark that was left alone, by its journal key;
   *     {@code null} for a restored one
   * @param leftOut the items the loadouts that came back lost, by loadout
   */
  record Result(
      @NotNull Map<String, String> reasons, @NotNull @Unmodifiable List<LeftOutPart> leftOut) {}

  /** The loadouts of one undo: what is decided and what waits for its ship. */
  @RequiredArgsConstructor
  final class Run {

    private final UndoScope scope;
    private final Map<UUID, ShipWrites> waiting = new TreeMap<>();
    private final Map<String, String> reasons = new HashMap<>();

    /** What each loadout that came back lost, by its id now. */
    private final Map<UUID, List<LeftOutPart>> leftOut = new HashMap<>();

    private void add(@NotNull List<ExchangeJournalEntry> group) {
      switch (journal.read(group)) {
        case null -> reasons.put(group.getFirst().getEntityKey(), ExchangeUndoService.GONE);
        case Linked linked -> decide(linked, null);
        case Changed changed -> writesOf(changed.shipId()).loadouts.add(changed);
        case Marked marked -> writesOf(marked.shipId()).marks.add(marked);
      }
    }

    private @NotNull ShipWrites writesOf(@NotNull UUID shipId) {
      return waiting.computeIfAbsent(shipId, _ -> new ShipWrites());
    }

    /**
     * Sets back the loadouts of the ships the undo stored again; those of a ship that did not come
     * back are gone.
     *
     * @param recreated the ships stored again
     * @return how every loadout and mark ended and what the ones that came back lost
     */
    @NotNull
    Result finish(@NotNull Collection<RecreatedShip> recreated) {
      Map<UUID, RecreatedShip> back =
          recreated.stream().collect(Collectors.toMap(RecreatedShip::formerId, ship -> ship));
      for (RecreatedShip ship : recreated) {
        for (LeftOutPart part : ship.loadouts().leftOut()) {
          leftOut.computeIfAbsent(part.loadoutId(), _ -> new ArrayList<>()).add(part);
        }
      }
      waiting.forEach((shipId, writes) -> {
        RecreatedShip ship = back.get(shipId);
        if (ship == null) {
          leave(writes, ExchangeUndoService.GONE);
        } else if (ship.identified()) {
          restore(target(ship), writes);
        } else {
          leave(writes, ExchangeUndoService.CHANGED_AFTERWARDS);
        }
      });
      waiting.clear();
      return new Result(
          reasons, leftOut.values().stream().flatMap(List::stream).sorted(LISTED).toList());
    }

    private @NotNull Target target(@NotNull RecreatedShip ship) {
      Map<UUID, Held> held =
          ship.loadouts().identified().stream()
              .collect(
                  Collectors.toMap(
                      RestoredLoadout::formerId,
                      loadout ->
                          new Held(
                              loadout.id(), loadout.labelVersion(), loadout.equipmentVersion())));
      Long activeVersion =
          ship.loadouts().identified().isEmpty()
              ? null
              : ship.loadouts().identified().getFirst().activeVersion();
      return new Target(ship.id(), held, activeVersion);
    }

    private void leave(@NotNull ShipWrites writes, @NotNull String reason) {
      for (Changed changed : writes.loadouts) {
        if (changed.after() != null) {
          decide(changed, reason);
        } else {
          decide(changed, changed.before() == null ? null : ExchangeUndoService.GONE);
        }
      }
      writes.marks.forEach(marked -> decide(marked, reason));
    }

    private void restore(@NotNull Target target, @NotNull ShipWrites writes) {
      Map<UUID, UUID> now = new HashMap<>();
      target.held().forEach((former, held) -> now.put(former, held.id()));
      Map<UUID, Changed> returning = new HashMap<>();
      List<LoadoutFormer> formers = new ArrayList<>();
      writes.loadouts.sort(Comparator.comparing(ExchangeLoadoutUndo::newest, WRITTEN).reversed());
      for (Changed changed : writes.loadouts) {
        LoadoutState before = changed.before();
        LoadoutState after = changed.after();
        Held held = after == null ? null : target.held().get(after.id());
        if (after != null && (held == null || !held.isAsWritten(after))) {
          decide(changed, ExchangeUndoService.CHANGED_AFTERWARDS);
        } else if (before != null) {
          returning.put(before.id(), changed);
          formers.add(new LoadoutFormer(held == null ? null : held.id(), before));
        } else {
          decide(changed, held == null ? null : takeAway(held.id()));
        }
      }
      restorer
          .restore(scope.member(), target.shipId(), formers)
          .forEach((former, restored) -> {
            decide(Objects.requireNonNull(returning.get(former)), reason(restored.restoration()));
            if (restored.id() != null) {
              now.put(former, restored.id());
              leftOut.put(restored.id(), restored.leftOut());
            }
          });
      for (Marked marked : writes.marks) {
        boolean moved =
            target.activeVersion() != null
                && target.activeVersion() != writes.lastActiveVersion(marked);
        decide(
            marked,
            moved
                ? ExchangeUndoService.CHANGED_AFTERWARDS
                : markAgain(target.shipId(), marked.before().loadoutId(), now));
      }
    }

    private @Nullable String takeAway(@NotNull UUID loadoutId) {
      String reason =
          reason(
              batch.attempt(commands -> {
                commands.delete(scope.member(), loadoutId);
                return loadoutId;
              }));
      if (reason == null) {
        leftOut.remove(loadoutId);
      }
      return reason;
    }

    private @Nullable String markAgain(
        @NotNull UUID shipId, @Nullable UUID former, @NotNull Map<UUID, UUID> now) {
      UUID wanted = former == null ? null : now.getOrDefault(former, former);
      long version = states.activeOf(scope.member(), shipId).activeVersion();
      return reason(
          batch.attempt(commands ->
              commands.changeActive(
                  scope.member(), shipId, new ActiveLoadoutRequest(wanted, version))));
    }

    /**
     * Notes how an entry ended and, when it was set back, takes back the links the client made to
     * the loadout. An id that pointed elsewhere before stays unlinked.
     *
     * @param writes the client's writes
     * @param reason why the entry was left alone, or {@code null} when it was set back
     */
    private void decide(@NotNull Writes writes, @Nullable String reason) {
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
