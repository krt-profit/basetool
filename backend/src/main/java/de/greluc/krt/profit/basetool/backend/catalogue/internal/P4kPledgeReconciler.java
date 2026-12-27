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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKey;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads p4kx's RSI identities into the catalogue (REQ-P4K-087): the active {@code shipStoreSlugs}
 * bindings give the rows holding their GUID an identity, and the pledge dataset finds, marks or
 * creates the ship types players cannot fly yet ({@link P4kPledgeMatcher}). A row holding a
 * playable ship's GUID, a retired row and an entry several rows match go to review; only a present
 * and complete dataset removes a mark. The dataset part is held as a whole when it would remove
 * more than half of the marks in force or newly mark more than {@value #MASS_GUARD_NEW_MARKS} types
 * holding a P4K GUID, until the admin overrides the guard. Runs after the orphan sweep, inside the
 * run's transaction; a preview reports the same rows and writes nothing.
 */
@Component
@RequiredArgsConstructor
class P4kPledgeReconciler {

  /** The most types holding a P4K GUID one run may newly mark without the admin's override. */
  static final int MASS_GUARD_NEW_MARKS = 5;

  /** The report field of an RSI identity. */
  static final String IDENTITY_FIELD = "rsiIdentity";

  /** The report field of RSI's production stage. */
  static final String STAGE_FIELD = "rsiProductionStatus";

  /** The report field of an entry's production stage the import does not know. */
  static final String STATUS_FIELD = P4kShipStorePledge.PRODUCTION_STATUS;

  private final ShipTypeRepository shipTypes;
  private final ShipTypeRsiIdentityRepository identities;
  private final EntityManager entityManager;

  /**
   * Reconciles the bindings and the pledge dataset of a run.
   *
   * @param catalogue the catalogue
   * @param context the run, already reconciled and swept
   * @return whether the dataset part applied only because of the override
   */
  boolean reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    P4kPledgeShips ships = P4kPledgeShips.of(shipTypes.findAll(), context);
    Map<Integer, ShipTypeRsiIdentity> stored = new HashMap<>();
    context
        .getShips()
        .settled(identities.findAll())
        .forEach(identity -> stored.put(identity.getRsiId(), identity));
    bind(catalogue.shipStoreSlugs(), ships, stored, context);
    Set<UUID> listed = new HashSet<>();
    ships.getRows().stream()
        .filter(ShipType::isRsiPledgeListed)
        .forEach(row -> listed.add(row.getId()));
    P4kShipStorePledges pledges = catalogue.shipStorePledges();
    P4kImportReport report = context.getReport();
    if (!pledges.isPresent()) {
      report.sweep(
          P4kKind.SHIP_PLEDGE,
          P4kSweepOutcome.SKIPPED_EMPTY,
          P4kMassGuard.Base.of(listed.size()),
          0);
      return false;
    }
    reportStamp(Objects.requireNonNull(pledges.snapshot()), report);
    boolean complete = catalogue.head().isComplete(P4kKind.SHIP_PLEDGE);
    Plan plan = plan(pledges.rows(), ships, stored.values(), catalogue.ships(), context);
    Set<UUID> removed = new HashSet<>(plan.conflicted());
    removed.retainAll(listed);
    if (complete) {
      listed.stream()
          .filter(id -> !plan.targets().containsKey(id) && !plan.held().contains(id))
          .forEach(removed::add);
    }
    boolean guarded =
        removesMoreThanHalf(listed.size(), removed.size())
            || newGuidMarks(plan, ships, listed) > MASS_GUARD_NEW_MARKS;
    if (guarded && !context.getMassGuard().releases(P4kKind.SHIP_PLEDGE, null, removed.size())) {
      report.sweep(
          P4kKind.SHIP_PLEDGE,
          P4kSweepOutcome.SKIPPED_MASS_GUARD,
          P4kMassGuard.Base.of(listed.size()),
          removed.size());
      return false;
    }
    report.sweep(
        P4kKind.SHIP_PLEDGE,
        complete ? P4kSweepOutcome.SWEPT : P4kSweepOutcome.SKIPPED_PARTIAL,
        P4kMassGuard.Base.of(listed.size()),
        removed.size());
    apply(plan, ships, stored, removed, context);
    return guarded;
  }

  /**
   * Gives the row holding each active binding's GUID the binding's RSI identity, moving one that a
   * binding now ties to another GUID; a retired or vanished binding leaves its identity in place.
   *
   * @param bindings the catalogue's {@code shipStoreSlugs} rows
   * @param ships the ship types as the run leaves them
   * @param stored the stored identities by RSI ship id, extended with the ones written
   * @param context the run
   */
  private void bind(
      @NotNull List<P4kShipStoreSlug> bindings,
      @NotNull P4kPledgeShips ships,
      @NotNull Map<Integer, ShipTypeRsiIdentity> stored,
      @NotNull P4kImportContext context) {
    Map<UUID, ShipType> byGuid = new HashMap<>();
    Map<UUID, ShipType> byId = new HashMap<>();
    for (ShipType row : ships.getRows()) {
      byId.put(row.getId(), row);
      UUID guid = ships.guid(row);
      if (guid != null) {
        byGuid.put(guid, row);
      }
    }
    for (P4kShipStoreSlug binding : bindings) {
      P4kShipStorePledge entry = fitting(binding.identity());
      reportUnreadable(entry, context.getReport());
      ShipType row =
          binding.isActive() && binding.rsiId() != null
              ? byGuid.get(P4kGuids.parse(binding.shipGuid()))
              : null;
      if (row == null) {
        continue;
      }
      ShipTypeRsiIdentity identity = stored.get(binding.rsiId());
      if (identity == null || !identity.getShipTypeId().equals(row.getId())) {
        ShipType before = identity == null ? null : byId.get(identity.getShipTypeId());
        context
            .getReport()
            .pledgeChanged(
                entry,
                null,
                IDENTITY_FIELD,
                before == null ? null : ships.name(before),
                ships.name(row));
      }
      stored.put(
          binding.rsiId(),
          write(identity, entry, row.getId(), RsiIdentitySource.STORE_SLUGS, context.isApply()));
    }
  }

  /**
   * Matches every dataset entry and records what needs no write: the review cases, the unmatched
   * entries and the unknown stages.
   *
   * @param entries the dataset's entries
   * @param ships the ship types as the run leaves them
   * @param stored the stored identities
   * @param shipRecords the catalogue's ships, for the playability of a row's GUID
   * @param context the run
   * @return the rows to mark, the rows to unmark for a conflict, the rows a review case names and
   *     the rows to create
   */
  @NotNull
  private Plan plan(
      @NotNull List<P4kShipStorePledge> entries,
      @NotNull P4kPledgeShips ships,
      @NotNull Collection<ShipTypeRsiIdentity> stored,
      @NotNull List<P4kShipDto> shipRecords,
      @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    P4kPledgeMatcher matcher =
        P4kPledgeMatcher.of(ships.getRows(), stored, ships::name, ships.manufacturerWords());
    Map<UUID, List<Reach>> reached = new LinkedHashMap<>();
    Map<UUID, ShipType> byId = new HashMap<>();
    List<P4kShipStorePledge> unmatched = new ArrayList<>();
    Set<UUID> held = new HashSet<>();
    for (P4kShipStorePledge stated : entries) {
      P4kShipStorePledge entry = fitting(stated);
      reportUnreadable(entry, report);
      UUID key = entry.parsedGuid();
      if (key == null) {
        report.unmatched(P4kKind.SHIP_PLEDGE, entry);
        continue;
      }
      RsiProductionStatus stage = stage(entry, report);
      switch (matcher.find(entry)) {
        case P4kPledgeMatcher.One(ShipType row, P4kPledgeMatchKey matchKey) -> {
          byId.put(row.getId(), row);
          reached
              .computeIfAbsent(row.getId(), _ -> new ArrayList<>())
              .add(new Reach(entry, matchKey, stage));
        }
        case P4kPledgeMatcher.Several(List<ShipType> found, P4kPledgeMatchKey _) -> {
          report.review(P4kKind.SHIP_PLEDGE, entry, key, P4kReviewReason.PLEDGE_AMBIGUOUS, null);
          found.forEach(row -> held.add(row.getId()));
        }
        case P4kPledgeMatcher.None _ -> unmatched.add(entry);
      }
    }
    Map<UUID, Target> targets = new LinkedHashMap<>();
    Set<UUID> conflicted = new HashSet<>();
    Map<UUID, P4kShipDto> records = recordsByGuid(shipRecords);
    reached.forEach((rowId, reaches) -> {
      ShipType row = Objects.requireNonNull(byId.get(rowId));
      List<Reach> kept = byIdentity(reaches, rowId, report);
      P4kReviewReason conflict = conflict(row, ships, records);
      if (kept.isEmpty()) {
        held.add(rowId);
        return;
      }
      if (conflict != null) {
        kept.forEach(reach ->
            report.review(
                P4kKind.SHIP_PLEDGE,
                reach.entry(),
                Objects.requireNonNull(reach.entry().parsedGuid()),
                conflict,
                rowId));
        conflicted.add(rowId);
        return;
      }
      targets.put(rowId, new Target(row, kept, stageOf(row, kept)));
    });
    return new Plan(targets, conflicted, held, creations(unmatched, ships, context));
  }

  /**
   * Keeps the entries that reached a row by RSI id or slug; when several entries reach one row, the
   * ones that reached it by name only go to review.
   *
   * @param reaches the entries that reached the row
   * @param rowId the row
   * @param report the run's report
   * @return the entries the row stands for
   */
  @NotNull
  private static List<Reach> byIdentity(
      @NotNull List<Reach> reaches, @NotNull UUID rowId, @NotNull P4kImportReport report) {
    if (reaches.size() == 1) {
      return reaches;
    }
    List<Reach> kept = new ArrayList<>();
    for (Reach reach : reaches) {
      if (reach.key() == P4kPledgeMatchKey.STORE_NAME) {
        report.review(
            P4kKind.SHIP_PLEDGE,
            reach.entry(),
            Objects.requireNonNull(reach.entry().parsedGuid()),
            P4kReviewReason.PLEDGE_AMBIGUOUS,
            rowId);
      } else {
        kept.add(reach);
      }
    }
    return kept;
  }

  /**
   * Returns why a found row may not carry the dataset's mark.
   *
   * @param row the row
   * @param ships the ship types as the run leaves them
   * @param records the catalogue's ships by GUID
   * @return {@link P4kReviewReason#PLEDGE_PLAYABLE_SHIP} for a row holding a playable ship's GUID,
   *     {@link P4kReviewReason#PLEDGE_RETIRED_ROW} for a retired row, else {@code null}
   */
  @Nullable
  private static P4kReviewReason conflict(
      @NotNull ShipType row,
      @NotNull P4kPledgeShips ships,
      @NotNull Map<UUID, P4kShipDto> records) {
    UUID guid = ships.guid(row);
    P4kShipDto record = guid == null ? null : records.get(guid);
    if (record != null
        && P4kClosedSet.parse(P4kShipPlayability.class, record.playability().value())
            == P4kShipPlayability.PLAYER) {
      return P4kReviewReason.PLEDGE_PLAYABLE_SHIP;
    }
    return ships.isRetired(row) ? P4kReviewReason.PLEDGE_RETIRED_ROW : null;
  }

  /**
   * Decides for each entry no row matches whether the run creates its ship type: only while the
   * admin ticked "create items and ships", under its short store name, with the manufacturer whose
   * abbreviation is the entry's RSI code. An unknown code or a name a type holds goes to review; an
   * entry whose slug nobody can tell may stand for a stored type, so it creates none.
   *
   * @param unmatched the entries no row matches
   * @param ships the ship types as the run leaves them
   * @param context the run
   * @return the creations
   */
  @NotNull
  private static List<Creation> creations(
      @NotNull List<P4kShipStorePledge> unmatched,
      @NotNull P4kPledgeShips ships,
      @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    Set<String> names = new HashSet<>();
    ships.getRows().forEach(row -> names.add(foldName(ships.name(row))));
    List<Creation> creations = new ArrayList<>();
    for (P4kShipStorePledge entry : unmatched) {
      String name = StringNormalization.blankToNull(entry.storeName());
      if (!context.isCreateItemsAndShips()
          || name == null
          || entry.keepsStored(P4kShipStorePledge.SLUG)) {
        report.unmatched(P4kKind.SHIP_PLEDGE, entry);
        continue;
      }
      List<Manufacturer> makers = makersOf(entry.manufacturerCode(), context);
      if (makers.size() != 1 || !names.add(foldName(name))) {
        report.review(
            P4kKind.SHIP_PLEDGE,
            entry,
            Objects.requireNonNull(entry.parsedGuid()),
            P4kReviewReason.PLEDGE_NOT_CREATABLE,
            null);
        continue;
      }
      creations.add(new Creation(entry, name.strip(), makers.getFirst(), stage(entry, null)));
    }
    return creations;
  }

  /**
   * Finds the manufacturers of an RSI code, by the abbreviations they hold within the run.
   *
   * @param code the code, or {@code null}
   * @param context the run
   * @return the manufacturers whose abbreviation is the code
   */
  @NotNull
  private static List<Manufacturer> makersOf(
      @Nullable String code, @NotNull P4kImportContext context) {
    return code == null ? List.of() : context.manufacturerRows().byClassName(code);
  }

  /**
   * Writes the plan: creates the new types, stores the entries' identities, marks the found and
   * created types with their stage, and removes the marks of the rows that left or conflict.
   *
   * @param plan the plan
   * @param ships the ship types as the run leaves them
   * @param stored the stored identities by RSI ship id
   * @param removed the rows whose mark goes
   * @param context the run
   */
  private void apply(
      @NotNull Plan plan,
      @NotNull P4kPledgeShips ships,
      @NotNull Map<Integer, ShipTypeRsiIdentity> stored,
      @NotNull Set<UUID> removed,
      @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    List<ShipType> touched = new ArrayList<>();
    Map<RsiProductionStatus, List<UUID>> marked = new HashMap<>();
    for (Creation creation : plan.creations()) {
      report.added(P4kKind.SHIP_PLEDGE, creation.entry());
      if (context.isApply()) {
        ShipType row = create(creation);
        P4kShipStorePledge entry = creation.entry();
        Integer rsiId = Objects.requireNonNull(entry.rsiId());
        stored.put(
            rsiId,
            write(stored.get(rsiId), entry, row.getId(), RsiIdentitySource.PLEDGE_DATASET, true));
        marked.computeIfAbsent(creation.stage(), _ -> new ArrayList<>()).add(row.getId());
        touched.add(row);
      }
    }
    Map<UUID, ShipType> byId = new HashMap<>();
    ships.getRows().forEach(row -> byId.put(row.getId(), row));
    for (Target target : plan.targets().values()) {
      ShipType row = target.row();
      boolean changed = identify(target, ships, stored, byId, context);
      Reach first = target.reaches().getFirst();
      if (!row.isRsiPledgeListed()) {
        report.pledgeChanged(
            first.entry(), first.key(), P4kImportReport.PLEDGE_LISTED_FIELD, "false", "true");
        changed = true;
      }
      if (row.getRsiProductionStatus() != target.stage()) {
        report.pledgeChanged(
            first.entry(),
            first.key(),
            STAGE_FIELD,
            nameOf(row.getRsiProductionStatus()),
            nameOf(target.stage()));
        changed = true;
      }
      report.matched(P4kKind.SHIP_PLEDGE, changed);
      if (changed) {
        marked.computeIfAbsent(target.stage(), _ -> new ArrayList<>()).add(row.getId());
        touched.add(row);
        context.getShips().markPledge(row, true, target.stage());
      }
    }
    for (UUID id : removed) {
      ShipType row = Objects.requireNonNull(byId.get(id));
      report.pledgeLeft(leavingEntry(row, ships, stored), vanishes(row, ships));
      context.getShips().markPledge(row, false, null);
      touched.add(row);
    }
    if (context.isApply()) {
      marked.forEach((stage, ids) -> shipTypes.changeRsiPledge(ids, true, stage));
      if (!removed.isEmpty()) {
        shipTypes.changeRsiPledge(removed, false, null);
      }
      touched.forEach(entityManager::refresh);
    }
  }

  /**
   * Stores the identities of the entries a target stands for and reports each new one.
   *
   * @param target the target
   * @param ships the ship types as the run leaves them
   * @param stored the stored identities by RSI ship id
   * @param byId the stored ship types by id
   * @param context the run
   * @return whether an identity was new to the row
   */
  private boolean identify(
      @NotNull Target target,
      @NotNull P4kPledgeShips ships,
      @NotNull Map<Integer, ShipTypeRsiIdentity> stored,
      @NotNull Map<UUID, ShipType> byId,
      @NotNull P4kImportContext context) {
    boolean added = false;
    UUID rowId = target.row().getId();
    for (Reach reach : target.reaches()) {
      Integer rsiId = Objects.requireNonNull(reach.entry().rsiId());
      ShipTypeRsiIdentity identity = stored.get(rsiId);
      if (identity == null || !identity.getShipTypeId().equals(rowId)) {
        ShipType before = identity == null ? null : byId.get(identity.getShipTypeId());
        context
            .getReport()
            .pledgeChanged(
                reach.entry(),
                reach.key(),
                IDENTITY_FIELD,
                before == null ? null : ships.name(before),
                ships.name(target.row()));
        added = true;
      }
      RsiIdentitySource source =
          identity != null && identity.getSource() == RsiIdentitySource.STORE_SLUGS
              ? RsiIdentitySource.STORE_SLUGS
              : RsiIdentitySource.PLEDGE_DATASET;
      stored.put(rsiId, write(identity, reach.entry(), rowId, source, context.isApply()));
    }
    return added;
  }

  /**
   * Creates or updates one RSI identity; a preview builds a detached copy and leaves the stored one
   * untouched.
   *
   * @param identity the stored identity of the RSI ship id, or {@code null}
   * @param entry the entry or binding naming it
   * @param shipTypeId the ship type that holds it
   * @param source the source writing it
   * @param apply whether the run writes
   * @return the saved identity, or the detached copy of a preview
   */
  @NotNull
  private ShipTypeRsiIdentity write(
      @Nullable ShipTypeRsiIdentity identity,
      @NotNull P4kShipStorePledge entry,
      @NotNull UUID shipTypeId,
      @NotNull RsiIdentitySource source,
      boolean apply) {
    ShipTypeRsiIdentity row = identity == null || !apply ? new ShipTypeRsiIdentity() : identity;
    row.setRsiId(Objects.requireNonNull(entry.rsiId()));
    row.setShipTypeId(shipTypeId);
    row.setSlug(
        identity != null && entry.keepsStored(P4kShipStorePledge.SLUG)
            ? identity.getSlug()
            : StringNormalization.blankToNull(entry.slug()));
    row.setStoreName(
        identity != null && entry.keepsStored(P4kShipStorePledge.STORE_NAME)
            ? identity.getStoreName()
            : StringNormalization.blankToNull(entry.storeName()));
    row.setSource(source);
    return apply ? identities.save(row) : row;
  }

  /**
   * Takes a slug and a store name no column holds as unreadable (REQ-P4K-003).
   *
   * @param entry the entry
   * @return the entry with the texts that can be stored
   */
  @NotNull
  private static P4kShipStorePledge fitting(@NotNull P4kShipStorePledge entry) {
    P4kColumnLimits limits = P4kColumnLimits.of(ShipTypeRsiIdentity.class);
    String slug = limits.held("slug", entry.slug());
    String storeName = limits.held("store_name", entry.storeName());
    Map<String, P4kGap> gaps = new HashMap<>(entry.gaps());
    if (!Objects.equals(slug, entry.slug())) {
      gaps.put(P4kShipStorePledge.SLUG, P4kGap.UNREADABLE);
    }
    if (!Objects.equals(storeName, entry.storeName())) {
      gaps.put(P4kShipStorePledge.STORE_NAME, P4kGap.UNREADABLE);
    }
    return new P4kShipStorePledge(
        entry.rsiId(), slug, storeName, entry.manufacturerCode(), entry.productionStatus(), gaps);
  }

  private static void reportUnreadable(
      @NotNull P4kShipStorePledge entry, @NotNull P4kImportReport report) {
    entry.unreadable().forEach(field -> report.unreadable(P4kKind.SHIP_PLEDGE, entry, field));
  }

  /**
   * Reports each text of the dataset's stamp that the run cannot store (REQ-P4K-003).
   *
   * @param snapshot the stamp
   * @param report the run's report
   */
  private static void reportStamp(
      @NotNull P4kPledgeSnapshot snapshot, @NotNull P4kImportReport report) {
    P4kImportRun.unheldStamps(snapshot)
        .forEach(field ->
            report.unreadableKey(
                new P4kUnreadKey(P4kKind.SHIP_PLEDGE, P4kPledgeSnapshot.DATASET, field, 1)));
  }

  /**
   * Creates the ship type of an entry no row matches.
   *
   * @param creation the creation
   * @return the saved ship type
   */
  @NotNull
  private ShipType create(@NotNull Creation creation) {
    ShipType row = new ShipType();
    row.setName(creation.name());
    row.setManufacturer(creation.manufacturer());
    row.setSourceSystems(GameItemSourceSystem.P4K);
    row.setRsiPledgeCreated(true);
    return shipTypes.saveAndFlush(row);
  }

  /**
   * Counts the types holding a P4K GUID the plan newly marks.
   *
   * @param plan the plan
   * @param ships the ship types as the run leaves them
   * @param listed the types marked before the run
   * @return how many types holding a GUID the run would newly mark
   */
  private static long newGuidMarks(
      @NotNull Plan plan, @NotNull P4kPledgeShips ships, @NotNull Set<UUID> listed) {
    return plan.targets().values().stream()
        .filter(target -> !listed.contains(target.row().getId()))
        .filter(target -> ships.guid(target.row()) != null)
        .count();
  }

  /**
   * Tells whether a type whose mark goes is listed by no source any more: the dataset created it,
   * and it holds no P4K GUID, no loaner-matrix mark and no live UEX or SC Wiki listing.
   *
   * @param row the type
   * @param ships the ship types as the run leaves them
   * @return {@code true} when it vanishes
   */
  private static boolean vanishes(@NotNull ShipType row, @NotNull P4kPledgeShips ships) {
    return row.isRsiPledgeCreated() && ships.guid(row) == null && !ships.isListedElsewhere(row);
  }

  /**
   * Returns the report record of a type whose mark goes: its lowest RSI identity.
   *
   * @param row the type
   * @param ships the ship types as the run leaves them
   * @param stored the stored identities by RSI ship id
   * @return the record
   */
  @NotNull
  private static P4kShipStorePledge leavingEntry(
      @NotNull ShipType row,
      @NotNull P4kPledgeShips ships,
      @NotNull Map<Integer, ShipTypeRsiIdentity> stored) {
    return stored.values().stream()
        .filter(identity -> identity.getShipTypeId().equals(row.getId()))
        .min(Comparator.comparingInt(ShipTypeRsiIdentity::getRsiId))
        .map(identity ->
            new P4kShipStorePledge(
                identity.getRsiId(), identity.getSlug(), ships.name(row), null, null))
        .orElseGet(() -> new P4kShipStorePledge(null, null, ships.name(row), null, null));
  }

  /**
   * Reads an entry's production stage and reports a stage the import does not know.
   *
   * @param entry the entry
   * @param report the run's report, or {@code null} to report nothing
   * @return the stage, or {@code null} when absent or unknown
   */
  @Nullable
  private static RsiProductionStatus stage(
      @NotNull P4kShipStorePledge entry, @Nullable P4kImportReport report) {
    String raw = entry.productionStatus();
    P4kPledgeProductionStatus status = P4kClosedSet.parse(P4kPledgeProductionStatus.class, raw);
    if (raw != null && status == null && report != null) {
      report.unknownValue(P4kKind.SHIP_PLEDGE, entry, STATUS_FIELD, raw);
    }
    return status == null ? null : status.getStage();
  }

  /**
   * Returns the stage of a row: the stored one while an entry it stands for does not tell its own.
   *
   * @param row the row
   * @param reaches the entries
   * @return the stage, or {@code null} when none is known
   */
  @Nullable
  private static RsiProductionStatus stageOf(@NotNull ShipType row, @NotNull List<Reach> reaches) {
    return reaches.stream()
            .anyMatch(reach -> reach.entry().keepsStored(P4kShipStorePledge.PRODUCTION_STATUS))
        ? row.getRsiProductionStatus()
        : earliest(reaches);
  }

  /**
   * Returns the earliest known stage of the entries a row stands for.
   *
   * @param reaches the entries
   * @return the earliest stage, or {@code null} when none is known
   */
  @Nullable
  private static RsiProductionStatus earliest(@NotNull List<Reach> reaches) {
    RsiProductionStatus earliest = null;
    for (Reach reach : reaches) {
      if (reach.stage() != null) {
        earliest = reach.stage().earlier(earliest);
      }
    }
    return earliest;
  }

  /**
   * Indexes the catalogue's ships by GUID.
   *
   * @param ships the ships
   * @return the first ship of each GUID
   */
  @NotNull
  private static Map<UUID, P4kShipDto> recordsByGuid(@NotNull List<P4kShipDto> ships) {
    Map<UUID, P4kShipDto> records = new HashMap<>();
    for (P4kShipDto ship : ships) {
      UUID guid = ship.parsedGuid();
      if (guid != null) {
        records.putIfAbsent(guid, ship);
      }
    }
    return records;
  }

  /**
   * Tells whether removing marks would take more than half of the marks in force.
   *
   * @param inForce the marks before the run
   * @param removed the marks the run would remove
   * @return {@code true} above half
   */
  static boolean removesMoreThanHalf(int inForce, int removed) {
    return (long) removed * 2 > inForce;
  }

  /**
   * Folds a ship type name for the uniqueness check of a creation.
   *
   * @param name the name, or {@code null}
   * @return the trimmed lower-case name, empty for {@code null}
   */
  @NotNull
  private static String foldName(@Nullable String name) {
    return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
  }

  /**
   * Returns a stage's name for the report.
   *
   * @param stage the stage, or {@code null}
   * @return its name, or {@code null}
   */
  @Nullable
  private static String nameOf(@Nullable RsiProductionStatus stage) {
    return stage == null ? null : stage.name();
  }

  /**
   * One entry that found a row.
   *
   * @param entry the entry
   * @param key the key that found the row
   * @param stage the entry's stage, or {@code null}
   */
  private record Reach(
      @NotNull P4kShipStorePledge entry,
      @NotNull P4kPledgeMatchKey key,
      @Nullable RsiProductionStatus stage) {}

  /**
   * A row the dataset marks.
   *
   * @param row the row
   * @param reaches the entries it stands for
   * @param stage the earliest stage they name, or {@code null}
   */
  private record Target(
      @NotNull ShipType row, @NotNull List<Reach> reaches, @Nullable RsiProductionStatus stage) {}

  /**
   * A ship type the run creates from an entry.
   *
   * @param entry the entry
   * @param name its name
   * @param manufacturer its manufacturer
   * @param stage the entry's stage, or {@code null}
   */
  private record Creation(
      @NotNull P4kShipStorePledge entry,
      @NotNull String name,
      @NotNull Manufacturer manufacturer,
      @Nullable RsiProductionStatus stage) {}

  /**
   * What the dataset does to the catalogue.
   *
   * @param targets the rows it marks, by id
   * @param conflicted the rows found for an entry that may not carry the mark
   * @param held the rows an entry that went to review names, which keep their mark meanwhile
   * @param creations the ship types it creates
   */
  private record Plan(
      @NotNull Map<UUID, Target> targets,
      @NotNull Set<UUID> conflicted,
      @NotNull Set<UUID> held,
      @NotNull List<Creation> creations) {}
}
