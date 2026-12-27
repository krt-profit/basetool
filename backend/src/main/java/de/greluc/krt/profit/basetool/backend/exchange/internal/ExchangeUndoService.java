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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.ConnectedAppsAuditEventType;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeUndoRunningException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto.LostLoadout;
import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedOnShip;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitSeatEligibility;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.function.SingletonSupplier;

/**
 * Undoes a client's writes since a point in time (REQ-XCH-022, REQ-XCH-046) — to the member's own
 * entries and to the org-stock entries the member wrote as a Logistician: each entry goes back to
 * its state before the client's first write in that span, unless something else has changed it
 * since the client's last one; Materialbörse offers a book-out lowered stay lowered. An admin's
 * bulk undo runs the same per member (REQ-XCH-034).
 */
@Service
@RequiredArgsConstructor
public class ExchangeUndoService {

  private static final String RESTORED = "restored";
  private static final String SKIPPED = "skipped";

  /** The resources whose undo writes ships or loaners of the member. */
  private static final Set<ExchangeResource> HANGAR =
      Collections.unmodifiableSet(EnumSet.of(ExchangeResource.SHIP, ExchangeResource.LOANER));

  private final ExchangeUndoLock undoLock;
  private final ExchangeUndoHierarchy hierarchy;
  private final LockWaitBound waitBound;
  private final ExchangeJournalRepository journalRepository;
  private final ExchangeClientRepository clientRepository;
  private final ExchangeBlueprintJournal blueprintJournal;
  private final ExchangeShipJournal shipJournal;
  private final ExchangeStockRestoration stockRestoration;
  private final ExchangeRefineryOrderJournal refineryOrderJournal;
  private final ExchangeLoanerJournal loanerJournal;
  private final ExchangeLoadoutUndo loadoutUndo;
  private final ExchangeShareUndo shareUndo;
  private final ExchangeUndoShipLocks shipLocks;
  private final ExchangeUndoLoaners undoLoaners;
  private final ExchangeUndoMarks undoMarks;
  private final ExchangeOrgUnitService orgUnitService;
  private final OrgUnitSeatEligibility seatEligibility;
  private final AuditRecorder auditRecorder;
  private final ExchangeLiveSync liveSync;
  private final ExchangeEntryLabels entryLabels;
  private final ExchangeChangeRetentionProperties retention;
  private final MeterRegistry meterRegistry;
  private final Clock clock = Clock.systemUTC();

  /**
   * Undoes a client's writes to the member's entries since a point in time, in one transaction.
   *
   * @param member the member
   * @param clientId the client
   * @param since the point in time; one older than the configured journal and change-log retention
   *     reaches only as far back as that retention
   * @return how many entries were restored, and the ones left alone with the reason
   * @throws NotFoundException when the client is not registered
   * @throws ExchangeUndoRunningException when another undo of the member runs
   * @throws org.springframework.dao.PessimisticLockingFailureException when something the undo sets
   *     back stayed locked; nothing is undone
   */
  @Transactional
  public @NotNull ExchangeUndoResultDto undo(
      @NotNull UUID member, @NotNull String clientId, @NotNull Instant since) {
    final ExchangeClient client =
        Entities.require(
            clientRepository.findWithCapabilitiesByClientId(clientId), () -> "Client not found");
    Outcome outcome =
        perform(
            member,
            clientId,
            since,
            null,
            null,
            orgUnitService.logisticianUnitsByOwnMembership(member));
    auditRecorder.record(
        ConnectedAppsAuditEventType.EXCHANGE_CHANGES_UNDONE,
        client.getId(),
        client.getClientId(),
        member,
        AuditDetails.of("restored", outcome.restored()).with("skipped", outcome.skipped().size()));
    Map<UUID, String> labels = entryLabels.label(outcome.skippedEntries());
    List<ExchangeUndoResultDto.Skipped> skipped = new ArrayList<>();
    for (int i = 0; i < outcome.skipped().size(); i++) {
      ExchangeJournalEntry entry = outcome.skippedEntries().get(i);
      skipped.add(
          new ExchangeUndoResultDto.Skipped(
              entry.getResource().name(),
              labels.get(entry.getId()),
              outcome.skipped().get(i).reason().name()));
    }
    Map<UUID, String> inactive = entryLabels.restoredLoadouts(outcome.inactive());
    return new ExchangeUndoResultDto(
        outcome.restored(),
        List.copyOf(skipped),
        inactive.values().stream().sorted().limit(ExchangeUndoResultDto.MAX_LISTED).toList(),
        inactive.size(),
        outcome.leftOut().stream()
            .limit(ExchangeUndoResultDto.MAX_LISTED)
            .map(ExchangeUndoResultDto.LeftOutItem::of)
            .toList(),
        outcome.leftOut().size(),
        outcome.lostLoadouts().stream().limit(ExchangeUndoResultDto.MAX_LISTED).toList(),
        outcome.lostLoadouts().size(),
        outcome.endedShares());
  }

  /**
   * Undoes a client's writes to one member's entries within an admin's bulk undo, in the caller's
   * transaction, and audits it for that member with the run (REQ-XCH-034).
   *
   * @param member the member
   * @param client the client
   * @param since the start of the span, already clamped to the retention
   * @param installationKey the one installation to undo, or {@code null} for all
   * @param resource the one resource to undo, or {@code null} for all
   * @param runId the bulk undo run
   * @return how many entries were restored, and the ones left alone
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Outcome undoWithinRun(
      @NotNull UUID member,
      @NotNull ExchangeClient client,
      @NotNull Instant since,
      @Nullable String installationKey,
      @Nullable ExchangeResource resource,
      @NotNull UUID runId) {
    Outcome outcome = perform(member, client.getClientId(), since, installationKey, resource, null);
    auditRecorder.record(
        ConnectedAppsAuditEventType.EXCHANGE_CHANGES_UNDONE,
        client.getId(),
        client.getClientId(),
        member,
        AuditDetails.of("restored", outcome.restored())
            .with("skipped", outcome.skipped().size())
            .with("run", runId));
    return outcome;
  }

  /**
   * Restores every entry in scope, brings the member's loaners in line once after the ships and
   * their loadouts, and refreshes the member's pages for what changed. Undos of one member run one
   * after the other, so an entry an undo sets back is closed when the next one reads the journal.
   * From the Profit hierarchy on it waits for each lock at most {@link LockWaitBound#MEMBER_WRITE},
   * because a patch change and the order writes behind it wait as long.
   *
   * @param member the member
   * @param clientId the client
   * @param since the start of the span; clamped to the retention
   * @param installationKey the one installation to undo, or {@code null} for all
   * @param resource the one resource to undo, or {@code null} for all
   * @param pools the units whose own membership makes the member a Logistician now, whose org-stock
   *     entries alone the member may set back; {@code null} for an admin's run, which sets back
   *     every one
   * @return the outcome
   */
  private @NotNull Outcome perform(
      @NotNull UUID member,
      @NotNull String clientId,
      @NotNull Instant since,
      @Nullable String installationKey,
      @Nullable ExchangeResource resource,
      @Nullable Set<UUID> pools) {
    undoLock.take(member, pools == null);
    Instant floor = clock.instant().minus(retention.maxAge());
    Instant from = since.isBefore(floor) ? floor : since;
    Map<String, List<ExchangeJournalEntry>> groups = new TreeMap<>();
    for (ExchangeJournalEntry entry : journalRepository.findUndoable(member, clientId, from)) {
      if ((installationKey != null && !installationKey.equals(entry.getInstallationKey()))
          || (resource != null && resource != entry.getResource())) {
        continue;
      }
      groups
          .computeIfAbsent(
              entry.getResource().name() + ':' + entry.getEntityKey(), _ -> new ArrayList<>())
          .add(entry);
    }
    boolean coversShares = resource == null || resource == ExchangeResource.LOADOUT;
    List<List<ExchangeJournalEntry>> ships = of(groups, EnumSet.of(ExchangeResource.SHIP));
    final ExchangeLoadoutWrites loadouts =
        loadoutUndo.read(of(groups, EnumSet.of(ExchangeResource.LOADOUT)), ships);
    hierarchy.lockFor(coversShares, groups.values());
    waitBound.untilTransactionEnds(LockWaitBound.MEMBER_WRITE);
    if (coversShares) {
      shareUndo.lock(member);
    }
    loadoutUndo.holdItems(
        loadouts, shipJournal.capturedLoadouts(ships), stockRestoration.itemsOf(groups.values()));
    refineryOrderJournal.lock(member, of(groups, EnumSet.of(ExchangeResource.REFINERY_ORDER)));
    ExchangeStockRestoration.Action stock =
        stockRestoration.prepare(member, groups.values(), pools);
    List<SharedOnShip> shares =
        coversShares ? shareUndo.find(member, clientId, from, installationKey) : List.of();
    ExchangeEntryRestorer.UndoScope scope =
        new ExchangeEntryRestorer.UndoScope(
            member,
            clientId,
            SingletonSupplier.of(() -> seatEligibility.findStampableOrgUnitIds(member)),
            shipLocks.lock(
                member,
                clientId,
                shipsOf(groups, loadouts, shares),
                !of(groups, HANGAR).isEmpty(),
                pools == null));
    final int endedShares = shareUndo.end(member, scope.ships(), shares);
    Map<String, ExchangeUndoSkipReason> reasons = new HashMap<>();
    groups.forEach((key, group) -> {
      if (!concernsLoadouts(group)) {
        reasons.put(key, restore(scope, stock, group));
      }
    });
    ExchangeLoadoutUndo.Result loadoutResult = loadoutUndo.restore(scope, loadouts);
    int restored = endedShares;
    List<ExchangeJournalEntry> skippedEntries = new ArrayList<>();
    List<Skipped> skipped = new ArrayList<>();
    List<ExchangeJournalEntry> inactive = new ArrayList<>();
    Set<ExchangeResource> touched = EnumSet.noneOf(ExchangeResource.class);
    if (endedShares > 0) {
      touched.add(ExchangeResource.LOADOUT);
      CommittedCount.of(counter(clientId, ExchangeResource.LOADOUT, RESTORED), endedShares);
    }
    List<List<ExchangeJournalEntry>> closed = new ArrayList<>();
    Set<UUID> refineryOrders = new LinkedHashSet<>();
    for (Map.Entry<String, List<ExchangeJournalEntry>> entry : groups.entrySet()) {
      List<ExchangeJournalEntry> group = entry.getValue();
      ExchangeJournalEntry newest = group.getFirst();
      ExchangeResource entryResource = newest.getResource();
      ExchangeUndoSkipReason reason =
          concernsLoadouts(group)
              ? loadoutResult.reasons().get(newest.getEntityKey())
              : reasons.get(entry.getKey());
      if (reason != null) {
        skippedEntries.add(newest);
        skipped.add(new Skipped(newest.getId(), entryResource, reason));
        CommittedCount.of(counter(clientId, entryResource, SKIPPED));
      } else {
        restored++;
        CommittedCount.of(counter(clientId, entryResource, RESTORED));
        if (concernsLoadouts(group) && loadoutResult.inactive().contains(newest.getEntityKey())) {
          inactive.add(group.getLast());
        }
      }
      if (reason == null || reason.changedTheEntry()) {
        closed.add(group);
        touched.add(entryResource);
        if (entryResource == ExchangeResource.REFINERY_ORDER) {
          refineryOrders.add(UUID.fromString(newest.getEntityKey()));
        }
      }
    }
    List<LostLoadout> lostLoadouts =
        touched.contains(ExchangeResource.SHIP)
            ? undoLoaners.settle(member, pools == null)
            : List.of();
    if (!closed.isEmpty()) {
      journalRepository.markUndone(
          closed.stream().flatMap(List::stream).map(ExchangeJournalEntry::getId).toList(),
          clock.instant());
      undoMarks.keep(scope, loadouts, loadoutResult.marksFrom(), closed);
    }
    touched.forEach(entryResource -> refresh(member, entryResource, refineryOrders));
    return new Outcome(
        restored,
        closed.size() + endedShares,
        List.copyOf(skipped),
        List.copyOf(skippedEntries),
        List.copyOf(inactive),
        loadoutResult.leftOut(),
        lostLoadouts,
        endedShares);
  }

  private static @NotNull List<List<ExchangeJournalEntry>> of(
      @NotNull Map<String, List<ExchangeJournalEntry>> groups,
      @NotNull Set<ExchangeResource> resources) {
    return groups.values().stream()
        .filter(group -> resources.contains(group.getFirst().getResource()))
        .toList();
  }

  /**
   * Lists every ship and loaner the undo touches.
   *
   * @param groups the client's writes by entry
   * @param loadouts its writes to loadouts and marks
   * @param shares the shares it started
   * @return the ids
   */
  private static @NotNull Set<UUID> shipsOf(
      @NotNull Map<String, List<ExchangeJournalEntry>> groups,
      @NotNull ExchangeLoadoutWrites loadouts,
      @NotNull List<SharedOnShip> shares) {
    Set<UUID> ids = new HashSet<>(loadouts.byShip().keySet());
    shares.forEach(shared -> ids.add(shared.shipId()));
    of(groups, HANGAR).stream()
        .map(group -> ExchangeIds.parse(group.getFirst().getEntityKey()))
        .filter(Objects::nonNull)
        .forEach(ids::add);
    return ids;
  }

  private static boolean concernsLoadouts(@NotNull List<ExchangeJournalEntry> group) {
    return group.getFirst().getResource() == ExchangeResource.LOADOUT;
  }

  private @Nullable ExchangeUndoSkipReason restore(
      @NotNull ExchangeEntryRestorer.UndoScope scope,
      @NotNull ExchangeStockRestoration.Action stock,
      @NotNull List<ExchangeJournalEntry> group) {
    ExchangeResource resource = group.getFirst().getResource();
    return resource == ExchangeResource.STOCK || resource == ExchangeResource.ORG_STOCK
        ? stockRestoration.restore(stock, group)
        : restorer(resource).restore(scope, group);
  }

  /**
   * Returns the restorer of a resource whose entries are set back one by one.
   *
   * @param resource the resource
   * @return its restorer
   * @throws IllegalStateException for stock and loadouts, whose entries are set back together
   */
  private @NotNull ExchangeEntryRestorer restorer(@NotNull ExchangeResource resource) {
    return switch (resource) {
      case BLUEPRINT -> blueprintJournal;
      case SHIP -> shipJournal;
      case STOCK, ORG_STOCK ->
          throw new IllegalStateException("Stock entries are restored together");
      case REFINERY_ORDER -> refineryOrderJournal;
      case LOANER -> loanerJournal;
      case LOADOUT -> throw new IllegalStateException("Loadouts are restored together");
      case LOADOUT_NOTE -> throw new IllegalStateException("A note is never undone");
    };
  }

  /**
   * Refreshes the member's open pages for a resource once the undo has committed.
   *
   * @param member the member
   * @param resource the resource
   * @param refineryOrders the refinery orders the undo set back
   */
  private void refresh(
      @NotNull UUID member, @NotNull ExchangeResource resource, @NotNull Set<UUID> refineryOrders) {
    switch (resource) {
      case BLUEPRINT -> liveSync.blueprintsChanged(member);
      case STOCK, ORG_STOCK -> liveSync.stockChanged(false);
      case SHIP, LOANER -> liveSync.hangarChanged(member);
      case LOADOUT, LOADOUT_NOTE -> liveSync.loadoutsChanged(member);
      case REFINERY_ORDER -> refineryOrderJournal.announce(member, refineryOrders);
      case null -> throw new NullPointerException("resource");
    }
  }

  /**
   * Returns the undo counter of one client, resource and outcome.
   *
   * @param clientId the client, a registered one
   * @param resource the resource
   * @param outcome {@code restored} or {@code skipped}
   * @return the counter
   */
  private @NotNull Counter counter(
      @NotNull String clientId, @NotNull ExchangeResource resource, @NotNull String outcome) {
    return meterRegistry.counter(
        ExchangeMetricNames.EXCHANGE_UNDO,
        MetricNames.TAG_CLIENT_ID,
        clientId,
        ExchangeMetricNames.TAG_RESOURCE,
        resource.name().toLowerCase(Locale.ROOT),
        MetricNames.TAG_OUTCOME,
        outcome);
  }

  /**
   * What an undo did for one member.
   *
   * @param restored how many entries were restored, an ended share counted as one
   * @param changed how many entries the undo changed: the restored ones and the marks it cleared
   * @param skipped the entries left alone, in the order they were met
   * @param skippedEntries the newest journal entry of each skipped entry, in the same order
   * @param inactive the client's first write to each restored loadout that is not active again,
   *     because someone else moved the mark ({@link ExchangeUndoSkipReason#ACTIVE_LOADOUT_CHANGED})
   * @param leftOut the items the restored loadouts lost, by loadout
   * @param lostLoadouts the loadouts that went with a loaner the undo ended, by loaner type
   * @param endedShares how many shares the client had started ended
   */
  public record Outcome(
      int restored,
      int changed,
      @NotNull @Unmodifiable List<Skipped> skipped,
      @NotNull @Unmodifiable List<ExchangeJournalEntry> skippedEntries,
      @NotNull @Unmodifiable List<ExchangeJournalEntry> inactive,
      @NotNull @Unmodifiable List<LeftOutPart> leftOut,
      @NotNull @Unmodifiable List<LostLoadout> lostLoadouts,
      int endedShares) {}

  /**
   * One entry an undo left alone.
   *
   * @param journalEntryId the entry's newest journal entry
   * @param resource the entry's resource
   * @param reason why
   */
  public record Skipped(
      @NotNull UUID journalEntryId,
      @NotNull ExchangeResource resource,
      @NotNull ExchangeUndoSkipReason reason) {}
}
