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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The state one P4K run shares across its per-kind reconcilers: whether it writes, its run, the
 * "create new items and ships" choice, the report, the manufacturer and resource-group indexes, the
 * rows claimed so far and the class names and names the catalogue repeats within a kind.
 */
public final class P4kImportContext {

  /** Whether the run writes (APPLY) or only computes (preview). */
  @Getter private final boolean apply;

  /** The apply time stamped on matched rows. */
  @Getter @NotNull private final Instant now;

  /** The run of an APPLY, {@code null} for a preview. */
  @Getter @Nullable private final UUID runId;

  /** Whether unmatched playable items and ships are created (REQ-P4K-009). */
  @Getter private final boolean createItemsAndShips;

  /** What the run's removals are measured against, and which of them the admin released. */
  @Getter(AccessLevel.PACKAGE)
  @Setter(AccessLevel.PACKAGE)
  private P4kMassGuard massGuard = P4kMassGuard.idle();

  /** The admin categories the APPLY deleted once no material referenced them (REQ-P4K-025). */
  @Getter @Setter private int adminCategoriesRetired;

  /** The report the run fills. */
  @Getter @NotNull private final P4kImportReport report;

  /** The matched manufacturers by P4K GUID, for the items and ships of the run. */
  private final Map<UUID, Manufacturer> manufacturerByGuid = new HashMap<>();

  private Set<UUID> auxiliaryManufacturerGuids = Set.of();

  /** The matched or created resource groups by P4K GUID, for the commodities of the run. */
  private final Map<UUID, MaterialCategory> resourceGroupByGuid = new HashMap<>();

  /** The matched or created blueprint categories by P4K GUID, for the blueprints of the run. */
  private final Map<UUID, BlueprintCategory> blueprintCategoryByGuid = new HashMap<>();

  /**
   * The unmatched manufacturers, held until the items and ships of the run decide whether a seeded
   * row references them (REQ-P4K-021).
   */
  private final P4kHeldManufacturers heldManufacturers = new P4kHeldManufacturers();

  /**
   * The manufacturer names the run wrote or seeded, folded ({@code P4kMatchKeys}), with their
   * claim.
   */
  private final Map<String, NameClaim> manufacturerNames = new HashMap<>();

  /** The manufacturer rows, indexed once when the manufacturers are reconciled. */
  @Nullable private P4kRowIndex<Manufacturer> manufacturerRows;

  /** The item rows, indexed once when the items are reconciled. */
  @Nullable private P4kRowIndex<GameItem> itemRows;

  /** The ship-type rows, indexed once when the ships are reconciled. */
  @Nullable private P4kRowIndex<ShipType> shipRows;

  /** The brands a ship's name can begin with, collected once the manufacturers are matched. */
  @Nullable private P4kShipBrands shipBrands;

  /** The material rows, indexed once when the commodities are reconciled. */
  @Nullable private P4kRowIndex<Material> commodityRows;

  /** The GUID that claimed each row in this run, per kind. */
  private final Map<P4kKind, Map<UUID, UUID>> claims = new EnumMap<>(P4kKind.class);

  /** The seeded rows this run retires before matching (REQ-P4K-052), per kind. */
  private final Map<P4kKind, Set<UUID>> retired = new EnumMap<>(P4kKind.class);

  /** The items whose rows cover a listed item, by the GUID of the covered one. */
  private final Map<UUID, P4kCoveringItems> coveredItems = new HashMap<>();

  /** The rows the run matched or created, per kind and P4K GUID. */
  private final Map<P4kKind, Map<UUID, P4kKeyedRow>> stamped = new EnumMap<>(P4kKind.class);

  /** The rows whose record left the game and that took another record over, per kind. */
  private final Map<P4kKind, Set<UUID>> moved = new EnumMap<>(P4kKind.class);

  /** What the sweep does with each kind, decided once per run. */
  private final Map<P4kKind, P4kSweepPlan> sweepPlans = new EnumMap<>(P4kKind.class);

  /**
   * The GUID, class name and name a preview gave each row; an APPLY writes them onto the row
   * instead.
   */
  private final P4kPreviewKeys previewKeys = new P4kPreviewKeys();

  /** The names an APPLY took off its rows; empty in a preview. */
  @Getter(AccessLevel.PACKAGE)
  @NotNull
  private final P4kReleasedNames releasedNames = new P4kReleasedNames();

  /** What the run gives the ship types besides their match keys. */
  @Getter(AccessLevel.PACKAGE)
  @NotNull
  private final P4kRunShips ships = new P4kRunShips(this);

  /** What identifies the catalogue's rows within the run. */
  @Getter(AccessLevel.PACKAGE)
  @NotNull
  private final P4kRunRows rows = new P4kRunRows(this);

  /** The rows the run merged into another, per kind. */
  private final Map<P4kKind, Set<UUID>> mergedAway = new EnumMap<>(P4kKind.class);

  /** The corrections the run laid over its catalogue, by kind and P4K GUID. */
  private Map<P4kKind, Map<UUID, P4kRecordCorrections>> corrections = Map.of();

  /** The row ids by P4K GUID the cross-kind references of the run read, per kind. */
  private final Map<P4kKind, P4kRowIds> rowIds = new EnumMap<>(P4kKind.class);

  /** The folded class names several records of a kind share; they never match by fallback. */
  private final Map<P4kKind, Set<String>> repeatedClassNames = new EnumMap<>(P4kKind.class);

  /** The folded names several records of a kind share; they never match by fallback. */
  private final Map<P4kKind, Set<String>> repeatedNames = new EnumMap<>(P4kKind.class);

  /**
   * The run's claim on a manufacturer name (REQ-P4K-021).
   *
   * @param rowId the row holding the name, {@code null} for a preview's seed, which saves no row
   */
  public record NameClaim(@Nullable UUID rowId) {}

  /**
   * Creates the context of a preview: it writes nothing, has no run, counts what "create new items
   * and ships" would create (REQ-P4K-009) and overrides no mass guard.
   *
   * @param catalogue the catalogue, scanned for repeated class names and names
   * @param now the time the preview runs at
   * @param adminClosed the stored review cases an admin closed, which the run does not report again
   * @return the context
   */
  @NotNull
  public static P4kImportContext forPreview(
      @NotNull P4kCatalogue catalogue,
      @NotNull Instant now,
      @NotNull Set<P4kReviewKey> adminClosed) {
    return new P4kImportContext(
        catalogue, false, now, null, new P4kApplyChoices(true, false, false), adminClosed);
  }

  /**
   * Creates the context of an APPLY.
   *
   * @param catalogue the catalogue, scanned for repeated class names and names
   * @param now the apply time stamped on matched rows
   * @param runId the run being recorded
   * @param choices the boxes the admin ticked
   * @param adminClosed the stored review cases an admin closed, which the run does not report again
   * @return the context
   */
  @NotNull
  public static P4kImportContext forApply(
      @NotNull P4kCatalogue catalogue,
      @NotNull Instant now,
      @NotNull UUID runId,
      @NotNull P4kApplyChoices choices,
      @NotNull Set<P4kReviewKey> adminClosed) {
    return new P4kImportContext(catalogue, true, now, runId, choices, adminClosed);
  }

  /**
   * Creates the context of one run.
   *
   * @param catalogue the catalogue, scanned for repeated class names and names
   * @param apply whether the run writes
   * @param now the apply time
   * @param runId the run of an APPLY, {@code null} for a preview
   * @param choices the boxes the run follows
   * @param adminClosed the stored review cases an admin closed
   */
  private P4kImportContext(
      @NotNull P4kCatalogue catalogue,
      boolean apply,
      @NotNull Instant now,
      @Nullable UUID runId,
      @NotNull P4kApplyChoices choices,
      @NotNull Set<P4kReviewKey> adminClosed) {
    this.apply = apply;
    this.now = now;
    this.runId = runId;
    this.createItemsAndShips = choices.createItemsAndShips();
    this.report = new P4kImportReport(adminClosed);
    indexRepeated(P4kKind.ITEM, catalogue.items());
    indexRepeated(P4kKind.SHIP, catalogue.ships());
    indexRepeated(P4kKind.COMMODITY, catalogue.commodities());
    indexRepeated(P4kKind.BLUEPRINT, catalogue.blueprints());
    indexRepeated(P4kKind.RESOURCE_GROUP, catalogue.resourceGroups());
    indexRepeated(P4kKind.BLUEPRINT_CATEGORY, catalogue.blueprintCategories());
  }

  /**
   * Keeps the corrections laid over the catalogue for the run's reconcilers.
   *
   * @param applied the corrections by kind and P4K GUID
   */
  void indexCorrections(@NotNull Map<P4kKind, Map<UUID, P4kRecordCorrections>> applied) {
    corrections = Map.copyOf(applied);
  }

  /**
   * Returns the corrections laid over a record.
   *
   * @param kind the kind
   * @param guid the record's GUID text, or {@code null}
   * @return its corrections, {@link P4kRecordCorrections#NONE} without any
   */
  @NotNull
  P4kRecordCorrections corrections(@NotNull P4kKind kind, @Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed == null
        ? P4kRecordCorrections.NONE
        : corrections.getOrDefault(kind, Map.of()).getOrDefault(parsed, P4kRecordCorrections.NONE);
  }

  /**
   * Whether several records of a kind share a class name, so it identifies none of them.
   *
   * @param kind the kind
   * @param className a class name, or {@code null}
   * @return {@code true} when the class name occurs more than once, ignoring case
   */
  public boolean isRepeatedClassName(@NotNull P4kKind kind, @Nullable String className) {
    return isIn(repeatedClassNames, kind, className);
  }

  /**
   * Whether several records of a kind share a name, so it identifies none of them.
   *
   * @param kind the kind
   * @param name a name, or {@code null}
   * @return {@code true} when the name occurs more than once, ignoring case
   */
  public boolean isRepeatedName(@NotNull P4kKind kind, @Nullable String name) {
    return isIn(repeatedNames, kind, name);
  }

  /**
   * Records a seeded row this run retires, so matching neither stamps it nor reviews it
   * (REQ-P4K-052); a preview records it too, so it reports what the APPLY does.
   *
   * @param kind the kind
   * @param rowId the row
   */
  public void retire(@NotNull P4kKind kind, @NotNull UUID rowId) {
    retired.computeIfAbsent(kind, _ -> new HashSet<>()).add(rowId);
  }

  /**
   * Whether this run retires a row.
   *
   * @param kind the kind
   * @param rowId the row, or {@code null} before it is saved
   * @return {@code true} when {@link #retire} recorded it
   */
  public boolean isRetired(@NotNull P4kKind kind, @Nullable UUID rowId) {
    return rowId != null && retired.getOrDefault(kind, Set.of()).contains(rowId);
  }

  /**
   * Records a row the run merges into another; an APPLY has deleted it, a preview leaves it out of
   * every later step.
   *
   * @param kind the kind
   * @param rowId the row
   */
  void mergeAway(@NotNull P4kKind kind, @NotNull UUID rowId) {
    mergedAway.computeIfAbsent(kind, _ -> new HashSet<>()).add(rowId);
  }

  /**
   * Whether the run merged a row into another.
   *
   * @param kind the kind
   * @param rowId the row, or {@code null} before it is saved
   * @return {@code true} when {@link #mergeAway} recorded it
   */
  boolean isMergedAway(@NotNull P4kKind kind, @Nullable UUID rowId) {
    return rowId != null && mergedAway.getOrDefault(kind, Set.of()).contains(rowId);
  }

  /**
   * Claims a row for a GUID within this run.
   *
   * @param kind the kind
   * @param rowId the row, or {@code null} for one a preview created, which only its own GUID finds
   * @param guid the GUID claiming it
   * @return {@code false} when another GUID already claimed the row in this run
   */
  public boolean claim(@NotNull P4kKind kind, @Nullable UUID rowId, @NotNull UUID guid) {
    if (rowId == null) {
      return true;
    }
    UUID previous = claims.computeIfAbsent(kind, _ -> new HashMap<>()).putIfAbsent(rowId, guid);
    return previous == null || previous.equals(guid);
  }

  /**
   * Stamps a matched or created row with its GUID, the apply time and the run (REQ-P4K-005,
   * REQ-P4K-007), and clears the sweep's stamp of a row that reappeared (REQ-P4K-011); a preview
   * only reports the reappearance, writes nothing and keeps the GUID for {@link #p4kUuid}.
   *
   * @param kind the kind
   * @param record the record that matched the row
   * @param row the row
   * @param guid the P4K GUID
   */
  public void stamp(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull P4kKeyedRow row,
      @NotNull UUID guid) {
    stamped.computeIfAbsent(kind, _ -> new HashMap<>()).put(guid, row);
    if (row.getP4kDeletedAt() != null) {
      report.reappeared(kind, record);
      if (apply) {
        row.setP4kDeletedAt(null);
      }
    }
    if (!apply) {
      previewKeys.stamp(kind, row, guid);
      return;
    }
    if (!Objects.equals(row.getP4kUuid(), guid)) {
      row.setP4kUuid(guid);
    }
    row.setP4kSyncedAt(now);
    row.setP4kSeenRunId(runId);
  }

  /**
   * Records that a row whose own record left the game took another record over (REQ-P4K-116): the
   * run finds that record's GUID on the row from here on, and the sweep leaves the row alone.
   *
   * @param kind the kind
   * @param guid the GUID of the record the row took over
   * @param row the row
   */
  void moved(@NotNull P4kKind kind, @NotNull UUID guid, @NotNull P4kKeyedRow row) {
    stamped.computeIfAbsent(kind, _ -> new HashMap<>()).put(guid, row);
    if (!apply) {
      previewKeys.stamp(kind, row, guid);
    }
    moved.computeIfAbsent(kind, _ -> new HashSet<>()).add(row.getId());
  }

  /**
   * Whether a row took another record over in this run.
   *
   * @param kind the kind
   * @param rowId the row
   * @return {@code true} when {@link #moved(P4kKind, UUID, P4kKeyedRow)} recorded it
   */
  boolean hasMoved(@NotNull P4kKind kind, @NotNull UUID rowId) {
    return moved.getOrDefault(kind, Set.of()).contains(rowId);
  }

  /**
   * Counts the rows that took another record over in this run, each instead of being marked as
   * gone.
   *
   * @param kind the kind
   * @return their number
   */
  int movedRows(@NotNull P4kKind kind) {
    return moved.getOrDefault(kind, Set.of()).size();
  }

  /**
   * Returns what the sweep does with a kind, decided on first use and kept for the rest of the run.
   *
   * @param kind the kind
   * @param planner decides it
   * @return the plan
   */
  @NotNull
  P4kSweepPlan sweepPlan(@NotNull P4kKind kind, @NotNull Function<P4kKind, P4kSweepPlan> planner) {
    return sweepPlans.computeIfAbsent(kind, planner);
  }

  /**
   * Returns the P4K GUID a row holds within this run: the one {@link #stamp} or {@link #moved} gave
   * it, else the stored one. Every match step reads a row's GUID here, so a preview, which writes
   * no GUID onto a row, matches the later records of its run as the APPLY does (REQ-P4K-007).
   *
   * @param kind the kind
   * @param row the row
   * @return the GUID, or {@code null} when the row holds none
   */
  @Nullable
  public UUID p4kUuid(@NotNull P4kKind kind, @NotNull P4kKeyedRow row) {
    UUID previewed = apply ? null : previewKeys.stamped(kind, row);
    return previewed != null ? previewed : row.getP4kUuid();
  }

  /**
   * Returns the reader of the P4K GUID a row of a kind holds within this run, for the kind's row
   * index and match rules.
   *
   * @param kind the kind
   * @param <T> the row type
   * @return reads a row's GUID as {@link #p4kUuid} does
   */
  @NotNull
  public <T extends P4kKeyedRow> Function<T, UUID> p4kUuids(@NotNull P4kKind kind) {
    return row -> p4kUuid(kind, row);
  }

  /**
   * Records a class name or name the run writes onto a row: an APPLY has set it on the row, a
   * preview keeps it for {@link #key}.
   *
   * @param kind the kind
   * @param row the row
   * @param key the key
   * @param value the value written
   */
  public void writeKey(
      @NotNull P4kKind kind,
      @NotNull P4kKeyedRow row,
      @NotNull P4kRowKey key,
      @NotNull String value) {
    if (!apply) {
      previewKeys.write(kind, row, key, value);
    }
  }

  /**
   * Returns the class name or name a row holds within this run: the one {@link #writeKey} recorded
   * in a preview, else the stored one. Every match step reads a row's class name and name here, so
   * a preview, which writes neither onto a row, matches the later records of its run as the APPLY
   * does (REQ-P4K-007).
   *
   * @param kind the kind
   * @param row the row
   * @param key the key
   * @param stored reads the key off the row
   * @param <T> the row type
   * @return the value, or {@code null} when the row holds none
   */
  @Nullable
  public <T extends P4kKeyedRow> String key(
      @NotNull P4kKind kind,
      @NotNull T row,
      @NotNull P4kRowKey key,
      @NotNull Function<T, String> stored) {
    String previewed = apply ? null : previewKeys.written(kind, row, key);
    return previewed != null ? previewed : stored.apply(row);
  }

  /**
   * Returns the reader of a class name or name a row of a kind holds within this run, for the
   * kind's row index and match rules.
   *
   * @param kind the kind
   * @param key the key
   * @param stored reads the key off the row
   * @param <T> the row type
   * @return reads the key as {@link #key} does
   */
  @NotNull
  public <T extends P4kKeyedRow> Function<T, String> keys(
      @NotNull P4kKind kind, @NotNull P4kRowKey key, @NotNull Function<T, String> stored) {
    return row -> key(kind, row, key, stored);
  }

  /**
   * Returns the rows the run matched or created so far, by P4K GUID; a preview holds the rows it
   * matched although it writes no GUID onto them.
   *
   * @param kind the kind
   * @return the rows by GUID; a created row has its id once an APPLY saved it, in a preview none
   */
  @NotNull
  @Unmodifiable
  public Map<UUID, P4kKeyedRow> stampedRows(@NotNull P4kKind kind) {
    return Map.copyOf(stamped.getOrDefault(kind, Map.of()));
  }

  /**
   * Keeps the items whose rows cover a listed item (REQ-P4K-054).
   *
   * @param guid the covered item's GUID
   * @param items the covering items
   */
  void coverItem(@NotNull UUID guid, @NotNull P4kCoveringItems items) {
    coveredItems.put(guid, items);
  }

  /**
   * Returns the items whose rows cover a listed item.
   *
   * @param guid the item's GUID, or {@code null}
   * @return the covering items, none when the run covered no item of the GUID
   */
  @NotNull
  P4kCoveringItems coveringItems(@Nullable UUID guid) {
    return guid == null
        ? P4kCoveringItems.NONE
        : coveredItems.getOrDefault(guid, P4kCoveringItems.NONE);
  }

  /**
   * Returns the row ids of a kind, read on first use and kept for the rest of the run.
   *
   * @param kind the kind
   * @param reader reads the kind's row ids
   * @return the row ids
   */
  @NotNull
  P4kRowIds rowIds(@NotNull P4kKind kind, @NotNull Function<P4kKind, P4kRowIds> reader) {
    return rowIds.computeIfAbsent(kind, reader);
  }

  /**
   * Keeps the manufacturer rows the manufacturer reconciler loaded for the rest of the run.
   *
   * @param rows the index
   */
  public void indexManufacturerRows(@NotNull P4kRowIndex<Manufacturer> rows) {
    manufacturerRows = rows;
  }

  /**
   * Returns the manufacturer rows; the manufacturers must be reconciled first.
   *
   * @return the index
   * @throws IllegalStateException before the manufacturers are reconciled
   */
  @NotNull
  public P4kRowIndex<Manufacturer> manufacturerRows() {
    return indexed(manufacturerRows, P4kKind.MANUFACTURER);
  }

  /**
   * Keeps the item rows the item reconciler loaded for the rest of the run.
   *
   * @param rows the index
   */
  public void indexItemRows(@NotNull P4kRowIndex<GameItem> rows) {
    itemRows = rows;
  }

  /**
   * Returns the item rows; the items must be reconciled first.
   *
   * @return the index
   * @throws IllegalStateException before the items are reconciled
   */
  @NotNull
  public P4kRowIndex<GameItem> itemRows() {
    return indexed(itemRows, P4kKind.ITEM);
  }

  /**
   * Keeps the ship-type rows the ship reconciler loaded for the rest of the run.
   *
   * @param rows the index
   */
  public void indexShipRows(@NotNull P4kRowIndex<ShipType> rows) {
    shipRows = rows;
  }

  /**
   * Returns the ship-type rows; the ships must be reconciled first.
   *
   * @return the index
   * @throws IllegalStateException before the ships are reconciled
   */
  @NotNull
  public P4kRowIndex<ShipType> shipRows() {
    return indexed(shipRows, P4kKind.SHIP);
  }

  /**
   * Keeps the material rows the commodity reconciler loaded for the rest of the run.
   *
   * @param rows the index
   */
  public void indexCommodityRows(@NotNull P4kRowIndex<Material> rows) {
    commodityRows = rows;
  }

  /**
   * Returns the material rows; the commodities must be reconciled first.
   *
   * @return the index
   * @throws IllegalStateException before the commodities are reconciled
   */
  @NotNull
  public P4kRowIndex<Material> commodityRows() {
    return indexed(commodityRows, P4kKind.COMMODITY);
  }

  /**
   * Returns an index the run built.
   *
   * @param rows the index, or {@code null} before its kind is reconciled
   * @param kind the kind, for the error
   * @param <T> the row type
   * @return the index
   * @throws IllegalStateException before the kind is reconciled
   */
  @NotNull
  private static <T extends P4kKeyedRow> P4kRowIndex<T> indexed(
      @Nullable P4kRowIndex<T> rows, @NotNull P4kKind kind) {
    if (rows == null) {
      throw new IllegalStateException("The " + kind + " rows are read before they are indexed.");
    }
    return rows;
  }

  /**
   * Indexes a matched or created manufacturer for the items and ships of the run.
   *
   * @param guid the manufacturer's GUID
   * @param manufacturer the manufacturer; a preview's created one is not saved and has no id
   */
  public void indexManufacturer(@NotNull UUID guid, @NotNull Manufacturer manufacturer) {
    manufacturerByGuid.put(guid, manufacturer);
  }

  /**
   * Returns a manufacturer the run matched or created.
   *
   * @param guid the manufacturer's GUID text, or {@code null}
   * @return the manufacturer, or {@code null}
   */
  @Nullable
  public Manufacturer manufacturer(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed == null ? null : manufacturerByGuid.get(parsed);
  }

  /**
   * Keeps the brands a ship's name can begin with; the ships are reconciled after it.
   *
   * @param brands the brands of this run's matched manufacturers
   */
  void indexShipBrands(@NotNull P4kShipBrands brands) {
    shipBrands = brands;
  }

  /**
   * Returns a ship's manufacturer: the brand its English name begins with, else the one its
   * manufacturer GUID resolves to (REQ-P4K-059). Its origin is the stricter of the ship's name,
   * which decides between the two, and the value that names the manufacturer (REQ-P4K-085).
   *
   * @param ship the ship record
   * @return the manufacturer with its origin, the absent value when neither resolves
   */
  @NotNull
  public P4kSourced<Manufacturer> shipManufacturer(@NotNull P4kShipDto ship) {
    P4kValueOrigin nameOrigin = P4kLocalisedText.originOf(ship.name());
    P4kSourced<Manufacturer> named =
        shipBrands == null ? P4kSourced.absent() : shipBrands.named(ship.nameEn());
    if (named.value() != null) {
      return new P4kSourced<>(named.value(), named.origin().and(nameOrigin));
    }
    Manufacturer byGuid = manufacturer(ship.manufacturerGuid().value());
    return byGuid == null
        ? P4kSourced.absent()
        : new P4kSourced<>(byGuid, ship.manufacturerGuid().origin().and(nameOrigin));
  }

  /** Keeps the GUIDs whose source records represent paint logos or shops. */
  void indexAuxiliaryManufacturers(@NotNull Set<UUID> guids) {
    auxiliaryManufacturerGuids = Set.copyOf(guids);
  }

  /** Checks whether an incoming manufacturer reference points to a known auxiliary record. */
  boolean isAuxiliaryManufacturer(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed != null && auxiliaryManufacturerGuids.contains(parsed);
  }

  /**
   * Indexes a matched or created resource group for the commodities of the run.
   *
   * @param guid the group's GUID
   * @param group the group
   */
  public void indexResourceGroup(@NotNull UUID guid, @NotNull MaterialCategory group) {
    resourceGroupByGuid.put(guid, group);
  }

  /**
   * Returns a resource group the run matched or created.
   *
   * @param guid the group's GUID text, or {@code null}
   * @return the group, or {@code null}
   */
  @Nullable
  public MaterialCategory resourceGroup(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed == null ? null : resourceGroupByGuid.get(parsed);
  }

  /**
   * Indexes a matched or created blueprint category for the blueprints of the run.
   *
   * @param guid the category's GUID
   * @param category the category
   */
  public void indexBlueprintCategory(@NotNull UUID guid, @NotNull BlueprintCategory category) {
    blueprintCategoryByGuid.put(guid, category);
  }

  /**
   * Returns a blueprint category the run matched or created.
   *
   * @param guid the category's GUID text, or {@code null}
   * @return the category, or {@code null}
   */
  @Nullable
  public BlueprintCategory blueprintCategory(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed == null ? null : blueprintCategoryByGuid.get(parsed);
  }

  /**
   * Returns the unmatched manufacturers the run holds until its items and ships are reconciled.
   *
   * @return the held manufacturers
   */
  @NotNull
  P4kHeldManufacturers heldManufacturers() {
    return heldManufacturers;
  }

  /**
   * Records that the run gave a manufacturer row a name, so a later seed of that name is a conflict
   * (REQ-P4K-021).
   *
   * @param name the name
   * @param rowId the holding row, {@code null} for a preview's seed
   */
  public void claimManufacturerName(@NotNull String name, @Nullable UUID rowId) {
    manufacturerNames.put(P4kMatchKeys.fold(name), new NameClaim(rowId));
  }

  /**
   * Returns the run's claim on a manufacturer name.
   *
   * @param name the name
   * @return the claim of the written or seeded row holding it, ignoring case, or {@code null} when
   *     the run gave no row this name
   */
  @Nullable
  public NameClaim manufacturerNameClaim(@NotNull String name) {
    return manufacturerNames.get(P4kMatchKeys.fold(name));
  }

  /**
   * Indexes the class names and the names several records of a kind share, each key on its own.
   *
   * @param kind the kind
   * @param records the records of the kind
   */
  void indexRepeated(@NotNull P4kKind kind, @NotNull List<? extends P4kRecord> records) {
    repeatedClassNames.put(kind, repeated(records, P4kRecord::className));
    repeatedNames.put(kind, repeated(records, P4kRecord::nameEn));
  }

  /**
   * Collects the values of one match key several records share.
   *
   * @param records the records of a kind
   * @param key reads the key of a record
   * @return the repeated values, folded
   */
  @NotNull
  private static Set<String> repeated(
      @NotNull List<? extends P4kRecord> records, @NotNull Function<P4kRecord, String> key) {
    Set<String> seen = new HashSet<>();
    Set<String> repeated = new HashSet<>();
    for (P4kRecord record : records) {
      String value = key.apply(record);
      if (value != null && !value.isBlank() && !seen.add(P4kMatchKeys.fold(value))) {
        repeated.add(P4kMatchKeys.fold(value));
      }
    }
    return repeated;
  }

  /**
   * Whether a key is among a kind's repeated values.
   *
   * @param repeated the repeated values per kind
   * @param kind the kind
   * @param key the key, or {@code null}
   * @return {@code true} when the key is set and repeated, ignoring case
   */
  private static boolean isIn(
      @NotNull Map<P4kKind, Set<String>> repeated, @NotNull P4kKind kind, @Nullable String key) {
    return key != null && repeated.getOrDefault(kind, Set.of()).contains(P4kMatchKeys.fold(key));
  }
}
