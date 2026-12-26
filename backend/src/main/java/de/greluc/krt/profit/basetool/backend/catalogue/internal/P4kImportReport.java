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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKey;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The change report and the counts of one P4K run while it is computed (REQ-P4K-008, REQ-P4K-014):
 * report rows and review cases in memory, persisted by {@link P4kImportRecorder} after an APPLY and
 * stored on the job after a preview. Report rows hold identifiers, short names and fact values,
 * never a game text.
 */
public final class P4kImportReport {

  /** The longest short name or class name a report row stores. */
  private static final int MAX_SHORT_TEXT = 255;

  /** The {@code field_name} of the row of a port flag p4kx does not interpret (REQ-P4K-040). */
  static final String PORT_FLAG_FIELD = "mountFlags.unknownWords";

  /** The {@code field_name} of the row of a port type on neither list of REQ-LOADOUT-029. */
  static final String PORT_TYPE_FIELD = "types";

  /** The {@code new_value} of the row of the records a kind repeats. */
  private static final String REPEATED = "repeated";

  /** The {@code field_name} of the row of the records a kind repeats. */
  private static final String GUID_FIELD = "guid";

  /** The {@code new_value} of the row of a value the catalogue cannot read. */
  private static final String UNREADABLE = "unreadable";

  /** The {@code field_name} of a {@link P4kChangeType#LOADOUT_ISSUES} row. */
  private static final String LOADOUT_FIELD = "loadout";

  /** The {@code field_name} of a {@link P4kChangeType#CONCEPT_OVERRIDE_CONTRADICTED} row. */
  private static final String CONCEPT_OVERRIDE_FIELD = "conceptOverride";

  /** The ships whose port tree the run wrote. */
  private int loadoutShips;

  /** The ports of those trees. */
  private int loadoutPorts;

  /** The items whose own port tree the run wrote. */
  private int loadoutItems;

  /** The ports of those item trees. */
  private int loadoutItemPorts;

  /** The ship links of the listed paints. */
  private int paintLinks;

  /** The field a pledge mark's report row names (REQ-P4K-087). */
  static final String PLEDGE_LISTED_FIELD = "rsiPledgeListed";

  /** The report rows, in the order the run found them. */
  private final List<P4kImportChange> changes = new ArrayList<>();

  /** The review cases, one per kind, GUID and reason. */
  private final Map<P4kReviewKey, ReviewFinding> reviews = new LinkedHashMap<>();

  /** The stored cases an admin closed; the run neither counts nor reports them again. */
  @NotNull private final Set<P4kReviewKey> adminClosed;

  /** The mutable counts per kind. */
  private final Map<P4kKind, Tally> tallies = new EnumMap<>(P4kKind.class);

  /** What the run did with the guarded tables, in run order. */
  private final List<P4kImportResultDto.Sweep> tableSweeps = new ArrayList<>();

  /** The holds of earlier runs this one leaves standing. */
  private final List<P4kImportResultDto.Hold> standingHolds = new ArrayList<>();

  /** The GUIDs of the records the run created a row from, or in a preview would, per kind. */
  private final Map<P4kKind, Set<UUID>> addedGuids = new EnumMap<>(P4kKind.class);

  /**
   * Creates the empty report of one run.
   *
   * @param adminClosed the stored review cases an admin closed as keep, hide or assign
   */
  public P4kImportReport(@NotNull Set<P4kReviewKey> adminClosed) {
    this.adminClosed = Set.copyOf(adminClosed);
  }

  /**
   * A review case the run found.
   *
   * @param kind the kind
   * @param guid the P4K GUID
   * @param reason why the record is on the review list
   * @param rowId the Basetool row, or {@code null} for a record without one
   */
  public record ReviewFinding(
      @NotNull P4kKind kind,
      @NotNull UUID guid,
      @NotNull P4kReviewReason reason,
      @Nullable UUID rowId) {}

  /**
   * Counts a matched and stamped row.
   *
   * @param kind the kind
   * @param enriched whether the run wrote at least one field of the row
   */
  public void matched(@NotNull P4kKind kind, boolean enriched) {
    Tally tally = tally(kind);
    tally.matched++;
    if (enriched) {
      tally.enriched++;
    }
  }

  /**
   * Records a catalogue record without a Basetool row.
   *
   * @param kind the kind
   * @param record the record
   */
  public void unmatched(@NotNull P4kKind kind, @NotNull P4kRecord record) {
    tally(kind).unmatched++;
    add(row(kind, record, P4kChangeType.UNMATCHED));
  }

  /**
   * Records a catalogue record a stored row already stands for, which needs neither a row of its
   * own nor a review case (REQ-P4K-050).
   *
   * @param kind the kind
   * @param record the record
   */
  public void covered(@NotNull P4kKind kind, @NotNull P4kRecord record) {
    add(row(kind, record, P4kChangeType.COVERED));
  }

  /**
   * Records a blueprint of a covered item that differs from the item's other blueprints
   * (REQ-P4K-028).
   *
   * @param record the blueprint record
   * @param itemName the covering item's name, or {@code null}
   * @param rivals the keys of the differing blueprints
   */
  void blueprintConflict(
      @NotNull P4kRecord record, @Nullable String itemName, @NotNull List<String> rivals) {
    P4kImportChange change = row(P4kKind.BLUEPRINT, record, P4kChangeType.BLUEPRINT_CONFLICT);
    change.setFieldName(P4kBlueprintValues.OUTPUT_ITEM);
    change.setOldValue(shorten(itemName));
    change.setNewValue(shorten(String.join(", ", rivals)));
    add(change);
  }

  /**
   * Records a twin merged into the row that stays: a second ship type into the row of its GUID
   * (REQ-P4K-053), a leftover material into the material that takes its identity (REQ-P4K-076…078).
   *
   * @param kind the kind
   * @param record the record the surviving row holds
   * @param retiredName the name of the row merged away
   * @param survivorName the name of the row that stays
   */
  public void merged(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @Nullable String retiredName,
      @Nullable String survivorName) {
    P4kImportChange change = row(kind, record, P4kChangeType.MERGED);
    change.setFieldName("name");
    change.setOldValue(shorten(retiredName));
    change.setNewValue(shorten(survivorName));
    add(change);
  }

  /**
   * Records a row the run created.
   *
   * @param kind the kind
   * @param record the record the row was created from
   */
  public void added(@NotNull P4kKind kind, @NotNull P4kRecord record) {
    tally(kind).created++;
    UUID guid = record.parsedGuid();
    if (guid != null) {
      addedGuids.computeIfAbsent(kind, _ -> new HashSet<>()).add(guid);
    }
    add(row(kind, record, P4kChangeType.ADDED));
  }

  /**
   * Whether the run created a row from a record, or in a preview would.
   *
   * @param kind the kind
   * @param guid the record's GUID
   * @return {@code true} when a row of the GUID was added in this run
   */
  public boolean isAdded(@NotNull P4kKind kind, @NotNull UUID guid) {
    return addedGuids.getOrDefault(kind, Set.of()).contains(guid);
  }

  /**
   * Records a field of a matched row the run writes (REQ-P4K-014).
   *
   * @param kind the kind
   * @param record the record
   * @param field the column written
   * @param oldValue the value before the run, {@code null} for none or for a game text
   * @param newValue the value written, {@code null} for a game text
   */
  public void changed(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String field,
      @Nullable String oldValue,
      @Nullable String newValue) {
    P4kImportChange change = row(kind, record, P4kChangeType.CHANGED);
    change.setFieldName(field);
    change.setOldValue(shorten(oldValue));
    change.setNewValue(shorten(newValue));
    add(change);
  }

  /**
   * Records a value of the export a live correction replaced (REQ-P4K-092).
   *
   * @param kind the kind
   * @param record the corrected record
   * @param field the field path and list index
   * @param rawValue the raw value as JSON, {@code null} for a game text
   * @param correctedValue the corrected value as JSON, {@code null} for a game text
   */
  public void corrected(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String field,
      @Nullable String rawValue,
      @Nullable String correctedValue) {
    P4kImportChange change = row(kind, record, P4kChangeType.CORRECTED);
    change.setFieldName(field);
    change.setOldValue(shorten(rawValue));
    change.setNewValue(shorten(correctedValue));
    add(change);
  }

  /**
   * Records a stamped row the run matched again (REQ-P4K-011).
   *
   * @param kind the kind
   * @param record the record
   */
  public void reappeared(@NotNull P4kKind kind, @NotNull P4kRecord record) {
    tally(kind).reappeared++;
    add(row(kind, record, P4kChangeType.REAPPEARED));
  }

  /**
   * Records a row the sweep stamps (REQ-P4K-011).
   *
   * @param kind the kind
   * @param row the P4K-known row the catalogue no longer lists
   */
  public void vanished(@NotNull P4kKind kind, @NotNull P4kKnownRow row) {
    tally(kind).vanished++;
    P4kImportChange change = new P4kImportChange();
    change.setKind(kind);
    change.setChangeType(P4kChangeType.VANISHED);
    change.setGuid(row.guid());
    change.setClassName(shorten(row.className()));
    change.setNameEn(shorten(row.name()));
    change.setStillLiveElsewhere(row.stillLiveElsewhere());
    add(change);
  }

  /**
   * Records what the sweep did with a kind, and a report row when it was skipped.
   *
   * @param kind the kind
   * @param outcome the sweep's outcome
   * @param base the kind's P4K-known rows the share is taken of
   * @param toStamp the rows the sweep stamps, or would have stamped
   */
  void sweep(
      @NotNull P4kKind kind,
      @NotNull P4kSweepOutcome outcome,
      P4kMassGuard.@NotNull Base base,
      int toStamp) {
    Tally tally = tally(kind);
    tally.sweep = outcome;
    tally.base = base;
    tally.toStamp = toStamp;
    addSkippedSweep(kind, null, outcome, base, toStamp);
  }

  /**
   * Records what the run did with the rows of a kind's table the catalogue no longer supports, and
   * a report row when it kept them (REQ-P4K-012).
   *
   * @param kind the kind the table belongs to
   * @param dataset the table's name in the report
   * @param outcome whether the rows were removed or why they were kept
   * @param base the table's rows the share is taken of
   * @param toRemove the rows the run removes, or would have removed
   */
  void sweepTable(
      @NotNull P4kKind kind,
      @NotNull String dataset,
      @NotNull P4kSweepOutcome outcome,
      P4kMassGuard.@NotNull Base base,
      int toRemove) {
    int removed = outcome == P4kSweepOutcome.SWEPT ? toRemove : 0;
    tableSweeps.add(
        new P4kImportResultDto.Sweep(
            kind, dataset, outcome, base.rows(), toRemove, removed, 0, stored(base)));
    addSkippedSweep(kind, dataset, outcome, base, toRemove);
  }

  /**
   * Records an earlier run's hold this one leaves standing, with its report row (REQ-P4K-012).
   *
   * @param hold the hold
   */
  void holdStands(P4kImportResultDto.@NotNull Hold hold) {
    standingHolds.add(hold);
    addSweepSkipped(hold.kind(), hold.dataset(), P4kMassGuard.HOLD_STANDS, hold.known(), 0);
  }

  /**
   * Returns the holds of earlier runs this one leaves standing.
   *
   * @return the holds, in the order they were recorded
   */
  @NotNull
  @Unmodifiable
  List<P4kImportResultDto.Hold> standingHolds() {
    return List.copyOf(standingHolds);
  }

  /**
   * Returns the stored rows of a base that counts fewer.
   *
   * @param base the base
   * @return their number, {@code null} when the base counts them all
   */
  @Nullable
  private static Integer stored(P4kMassGuard.@NotNull Base base) {
    return base.isHeld() ? base.stored() : null;
  }

  /**
   * Adds the report row of a skipped sweep; it names a base that counts fewer rows than are stored.
   *
   * @param kind the kind
   * @param dataset the name of a table, {@code null} for the kind itself
   * @param outcome the outcome; a sweep that ran has no row
   * @param base the rows the share is taken of
   * @param toRemove the rows it would have stamped or removed
   */
  private void addSkippedSweep(
      @NotNull P4kKind kind,
      @Nullable String dataset,
      @NotNull P4kSweepOutcome outcome,
      P4kMassGuard.@NotNull Base base,
      int toRemove) {
    if (outcome == P4kSweepOutcome.SWEPT) {
      return;
    }
    String reason =
        outcome == P4kSweepOutcome.SKIPPED_MASS_GUARD && base.isHeld()
            ? P4kMassGuard.HELD_BASE
            : outcome.name();
    addSweepSkipped(kind, dataset, reason, base.rows(), toRemove);
  }

  private void addSweepSkipped(
      @NotNull P4kKind kind,
      @Nullable String dataset,
      @NotNull String reason,
      int rows,
      int toRemove) {
    P4kImportChange change = new P4kImportChange();
    change.setKind(kind);
    change.setChangeType(P4kChangeType.SWEEP_SKIPPED);
    change.setClassName(dataset);
    change.setFieldName(reason);
    change.setOldValue(Integer.toString(rows));
    change.setNewValue(Integer.toString(toRemove));
    add(change);
  }

  /**
   * Returns what the run did with the guarded tables.
   *
   * @return the sweep results in run order
   */
  @NotNull
  @Unmodifiable
  List<P4kImportResultDto.Sweep> tableSweeps() {
    return List.copyOf(tableSweeps);
  }

  /**
   * Records a matched row whose SC Wiki UUID differs from the P4K GUID (REQ-P4K-007).
   *
   * @param kind the kind
   * @param record the record
   * @param wikiColumn the column holding the Wiki UUID
   * @param wikiUuid the Wiki UUID the row keeps
   */
  public void identityMismatch(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String wikiColumn,
      @NotNull UUID wikiUuid) {
    tally(kind).identityMismatches++;
    P4kImportChange change = row(kind, record, P4kChangeType.IDENTITY_MISMATCH);
    change.setFieldName(wikiColumn);
    change.setOldValue(wikiUuid.toString());
    change.setNewValue(record.guid());
    add(change);
  }

  /**
   * Records a closed-set value the import does not know (REQ-P4K-003).
   *
   * @param kind the kind
   * @param record the record
   * @param field the catalogue field, e.g. {@code playability}
   * @param value the unknown value
   */
  public void unknownValue(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String field,
      @NotNull String value) {
    tally(kind).unknownValues++;
    P4kImportChange change = row(kind, record, P4kChangeType.UNKNOWN_VALUE);
    change.setFieldName(field);
    change.setNewValue(shorten(value));
    add(change);
  }

  /**
   * Records a value the catalogue states but cannot read (REQ-P4K-003).
   *
   * @param kind the kind
   * @param record the record
   * @param field the column or catalogue field
   */
  public void unreadable(@NotNull P4kKind kind, @NotNull P4kRecord record, @NotNull String field) {
    unknownValue(kind, record, field, UNREADABLE);
  }

  /**
   * Records a value when the catalogue states it but cannot read it.
   *
   * @param kind the kind
   * @param record the record
   * @param field the column or catalogue field
   * @param value the value
   */
  public void ifUnreadable(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String field,
      @NotNull P4kSourced<?> value) {
    if (value.gap() == P4kGap.UNREADABLE) {
      unreadable(kind, record, field);
    }
  }

  /**
   * Records a text when the record names it but the catalogue cannot give it.
   *
   * @param kind the kind
   * @param record the record
   * @param field the column or catalogue field
   * @param text the text, or {@code null}
   */
  public void ifUnreadable(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String field,
      @Nullable P4kLocalisedText text) {
    if (P4kLocalisedText.isUnreadable(text)) {
      unreadable(kind, record, field);
    }
  }

  /**
   * Records the rows of a dataset whose key cannot be read, which belong to a record nobody can
   * name (REQ-P4K-003); {@code class_name} holds the dataset and {@code old_value} the number of
   * rows.
   *
   * @param key the dataset, its key field and the number of rows
   */
  public void unreadableKey(@NotNull P4kUnreadKey key) {
    countedRows(key.kind(), key.dataset(), key.field(), key.rows(), UNREADABLE);
  }

  /**
   * Records the records of a kind that repeat the GUID of an earlier one, which the run leaves out
   * (REQ-P4K-082); {@code class_name} holds the kind's catalogue field and {@code old_value} their
   * number.
   *
   * @param kind the kind
   * @param records the number of records left out
   */
  public void repeatedRecords(@NotNull P4kKind kind, int records) {
    countedRows(kind, kind.getCatalogueField(), GUID_FIELD, records, REPEATED);
  }

  private void countedRows(
      @NotNull P4kKind kind,
      @NotNull String dataset,
      @NotNull String field,
      int rows,
      @NotNull String finding) {
    tally(kind).unknownValues++;
    P4kImportChange change = new P4kImportChange();
    change.setKind(kind);
    change.setChangeType(P4kChangeType.UNKNOWN_VALUE);
    change.setClassName(dataset);
    change.setFieldName(field);
    change.setOldValue(String.valueOf(rows));
    change.setNewValue(finding);
    add(change);
  }

  /**
   * Records a value of a loadout port nobody interprets, once per run and kind (REQ-P4K-040);
   * {@code old_value} holds how many ports of the kind carry it.
   *
   * @param kind the kind of the ports' owners, {@link P4kKind#SHIP} or {@link P4kKind#ITEM}
   * @param owner the first owner of a port that carries it
   * @param field the catalogue field, {@link #PORT_FLAG_FIELD} or {@link #PORT_TYPE_FIELD}
   * @param value the value
   * @param ports the ports that carry it
   */
  public void unknownPortValue(
      @NotNull P4kKind kind,
      @NotNull P4kRecord owner,
      @NotNull String field,
      @NotNull String value,
      int ports) {
    tally(kind).unknownValues++;
    P4kImportChange change = row(kind, owner, P4kChangeType.UNKNOWN_VALUE);
    change.setFieldName(field);
    change.setOldValue(Integer.toString(ports));
    change.setNewValue(shorten(value));
    add(change);
  }

  /**
   * Records a review case once per kind, GUID and reason, with its {@code REVIEW} report row; a
   * case an admin closed is neither counted nor reported again (REQ-P4K-016).
   *
   * @param kind the kind
   * @param record the record
   * @param guid the record's P4K GUID
   * @param reason why the record is on the review list
   * @param rowId the Basetool row, or {@code null}
   * @return {@code false} when an admin closed the case
   */
  public boolean review(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull UUID guid,
      @NotNull P4kReviewReason reason,
      @Nullable UUID rowId) {
    P4kReviewKey key = new P4kReviewKey(kind, guid, reason);
    if (adminClosed.contains(key)) {
      return false;
    }
    if (reviews.putIfAbsent(key, new ReviewFinding(kind, guid, reason, rowId)) == null) {
      tally(kind).review++;
      P4kImportChange change = row(kind, record, P4kChangeType.REVIEW);
      change.setFieldName(reason.name());
      add(change);
    }
    return true;
  }

  /**
   * Records a write of the pledge dataset or a {@code shipStoreSlugs} binding onto a ship type
   * (REQ-P4K-087), with the key a dataset entry found the row by.
   *
   * @param entry the entry or binding, as a pledge record
   * @param key the key that found the row, {@code null} for a binding or a created row
   * @param field the fact written
   * @param oldValue the value before the run, or {@code null}
   * @param newValue the value written, or {@code null}
   */
  public void pledgeChanged(
      @NotNull P4kRecord entry,
      @Nullable P4kPledgeMatchKey key,
      @NotNull String field,
      @Nullable String oldValue,
      @Nullable String newValue) {
    P4kImportChange change = row(P4kKind.SHIP_PLEDGE, entry, P4kChangeType.CHANGED);
    change.setMatchKey(key);
    change.setFieldName(field);
    change.setOldValue(shorten(oldValue));
    change.setNewValue(shorten(newValue));
    add(change);
  }

  /**
   * Records a ship type the complete pledge dataset no longer lists (REQ-P4K-087): {@code VANISHED}
   * once for a type the dataset created that no source lists any more, else the mark's removal.
   *
   * @param entry the type's RSI identity, as a pledge record
   * @param vanished whether no source lists the type any more
   */
  public void pledgeLeft(@NotNull P4kRecord entry, boolean vanished) {
    if (vanished) {
      tally(P4kKind.SHIP_PLEDGE).vanished++;
      add(row(P4kKind.SHIP_PLEDGE, entry, P4kChangeType.VANISHED));
    } else {
      pledgeChanged(entry, null, PLEDGE_LISTED_FIELD, "true", "false");
    }
  }

  /**
   * Records a ship's or an item's loadout that was not read in full (REQ-P4K-040, REQ-P4K-101).
   *
   * @param kind the kind of the loadout's owner, {@link P4kKind#SHIP} or {@link P4kKind#ITEM}
   * @param owner the ship or item the loadout belongs to
   * @param issues the loadout's issue codes, possibly empty
   * @param unresolvedPorts the ports whose attachment could not be resolved
   */
  public void loadoutIssues(
      @NotNull P4kKind kind,
      @NotNull P4kRecord owner,
      @NotNull List<String> issues,
      int unresolvedPorts) {
    P4kImportChange change = row(kind, owner, P4kChangeType.LOADOUT_ISSUES);
    change.setFieldName(LOADOUT_FIELD);
    change.setOldValue(String.join(",", issues));
    change.setNewValue(Integer.toString(unresolvedPorts));
    add(change);
  }

  /**
   * Records a ship type whose concept-ship override contradicts the run's result (REQ-P4K-081);
   * {@code old_value} holds the status the sources give it, {@code new_value} the override.
   *
   * @param guid the P4K GUID the ship type holds after the run, or {@code null}
   * @param className its class name after the run, or {@code null}
   * @param name its name after the run, or {@code null}
   * @param sources the status the sources give it
   * @param override its override
   */
  void conceptOverrideContradicted(
      @Nullable UUID guid,
      @Nullable String className,
      @Nullable String name,
      @NotNull ShipTypeStatus sources,
      @NotNull ConceptOverride override) {
    P4kImportChange change = new P4kImportChange();
    change.setKind(P4kKind.SHIP);
    change.setChangeType(P4kChangeType.CONCEPT_OVERRIDE_CONTRADICTED);
    change.setGuid(guid);
    change.setClassName(shorten(className));
    change.setNameEn(shorten(name));
    change.setFieldName(CONCEPT_OVERRIDE_FIELD);
    change.setOldValue(sources.name());
    change.setNewValue(override.name());
    add(change);
  }

  /**
   * Counts a ship whose port tree the run stores, rewritten or found unchanged, or would store.
   *
   * @param ports the ports of the tree, nested ones included
   */
  public void loadoutWritten(int ports) {
    loadoutShips++;
    loadoutPorts += ports;
  }

  /**
   * Counts an item whose own port tree the run stores, rewritten or found unchanged, or would store
   * (REQ-P4K-101).
   *
   * @param ports the ports of the tree, nested ones included
   */
  public void itemLoadoutWritten(int ports) {
    loadoutItems++;
    loadoutItemPorts += ports;
  }

  /**
   * Counts the ship links of a listed paint.
   *
   * @param links the ship types the paint is linked to
   */
  public void paintLinked(int links) {
    paintLinks += links;
  }

  /**
   * Returns the ships whose port tree the run wrote.
   *
   * @return the ship count
   */
  public int loadoutShips() {
    return loadoutShips;
  }

  /**
   * Returns the ports of the trees the run wrote.
   *
   * @return the port count
   */
  public int loadoutPorts() {
    return loadoutPorts;
  }

  /**
   * Returns the items whose own port tree the run wrote.
   *
   * @return the item count
   */
  public int loadoutItems() {
    return loadoutItems;
  }

  /**
   * Returns the ports of the item trees the run wrote.
   *
   * @return the port count
   */
  public int loadoutItemPorts() {
    return loadoutItemPorts;
  }

  /**
   * Returns the ship links of the paints the run listed.
   *
   * @return the link count
   */
  public int paintLinks() {
    return paintLinks;
  }

  /**
   * Returns the counts of one kind.
   *
   * @param kind the kind
   * @param completeness the kind's completeness in the catalogue
   * @return the counts
   */
  @NotNull
  public P4kImportResultDto.Counts counts(
      @NotNull P4kKind kind, @NotNull P4kCompleteness completeness) {
    Tally t = tally(kind);
    return new P4kImportResultDto.Counts(
        completeness,
        t.matched,
        t.enriched,
        t.identityMismatches,
        t.created,
        t.unmatched,
        t.review,
        t.unknownValues);
  }

  /**
   * Returns the sweep result of one kind.
   *
   * @param kind the kind
   * @return the sweep result; its outcome is {@code null} when no sweep was decided for the kind
   */
  @NotNull
  public P4kImportResultDto.Sweep sweepResult(@NotNull P4kKind kind) {
    Tally t = tally(kind);
    return new P4kImportResultDto.Sweep(
        kind, null, t.sweep, t.base.rows(), t.toStamp, t.vanished, t.reappeared, stored(t.base));
  }

  /**
   * Finds the P4K GUIDs that the sweep marked as vanished.
   *
   * @param kind the kind whose final live set is needed
   * @return the vanished GUIDs
   */
  @NotNull
  @Unmodifiable
  Set<UUID> vanishedGuids(@NotNull P4kKind kind) {
    return changes.stream()
        .filter(
            change -> change.getKind() == kind && change.getChangeType() == P4kChangeType.VANISHED)
        .map(P4kImportChange::getGuid)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Tells whether the run wrote a row of a kind, or in a preview would: created, merged, changed,
   * stamped or brought back one ({@link P4kChangeType#writesRow()}).
   *
   * @param kind the kind
   * @return {@code true} when a report row of the kind stands for a written row
   */
  public boolean wroteRowsOf(@NotNull P4kKind kind) {
    return changes.stream()
        .anyMatch(change -> change.getKind() == kind && change.getChangeType().writesRow());
  }

  /**
   * Returns the report rows, without their run id.
   *
   * @return the rows in the order found
   */
  @NotNull
  @Unmodifiable
  public List<P4kImportChange> changes() {
    return List.copyOf(changes);
  }

  /**
   * Returns the review cases.
   *
   * @return the cases in the order found
   */
  @NotNull
  @Unmodifiable
  public List<ReviewFinding> reviews() {
    return List.copyOf(reviews.values());
  }

  /**
   * Appends a report row at the next position.
   *
   * @param change the row
   */
  private void add(@NotNull P4kImportChange change) {
    change.setPosition(changes.size());
    changes.add(change);
  }

  /**
   * Returns the tally of a kind, creating it on first use.
   *
   * @param kind the kind
   * @return the tally
   */
  @NotNull
  private Tally tally(@NotNull P4kKind kind) {
    return tallies.computeIfAbsent(kind, _ -> new Tally());
  }

  /**
   * Builds a report row with the record's identifiers.
   *
   * @param kind the kind
   * @param record the record
   * @param type the change type
   * @return the unsaved row
   */
  @NotNull
  private static P4kImportChange row(
      @NotNull P4kKind kind, @NotNull P4kRecord record, @NotNull P4kChangeType type) {
    P4kImportChange change = new P4kImportChange();
    change.setKind(kind);
    change.setChangeType(type);
    change.setGuid(record.parsedGuid());
    change.setClassName(shorten(record.className()));
    change.setNameEn(shorten(record.reportName()));
    change.setRecordPath(record.recordPath());
    return change;
  }

  /**
   * Cuts a short text to the column width.
   *
   * @param text the text, or {@code null}
   * @return the text cut to {@value #MAX_SHORT_TEXT} characters, or {@code null}
   */
  @Nullable
  private static String shorten(@Nullable String text) {
    return text == null || text.length() <= MAX_SHORT_TEXT
        ? text
        : text.substring(0, MAX_SHORT_TEXT);
  }

  /** The mutable counts of one kind. */
  private static final class Tally {
    private int matched;
    private int enriched;
    private int identityMismatches;
    private int created;
    private int unmatched;
    private int review;
    private int unknownValues;
    private int reappeared;
    private int vanished;
    private P4kMassGuard.Base base = P4kMassGuard.Base.of(0);
    private int toStamp;
    @Nullable private P4kSweepOutcome sweep;
  }
}
