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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's {@code starmapObjects} into {@code starmap_object} (REQ-P4K-034): every
 * record with a GUID is matched by that GUID or added, the P4K's columns are mirrored onto it, and
 * the parent and storage-inventory links are set once the whole kind is known, so the order of the
 * records does not matter. The storage registration (REQ-P4K-083) is mirrored only from a catalogue
 * that states it completely and kept otherwise. An APPLY attests the origin of each value it stores
 * (REQ-P4K-085); a preview reports the same and writes nothing.
 */
@Component
@RequiredArgsConstructor
public class P4kStarmapReconciler {

  /** The kind this reconciler owns. */
  private static final P4kKind KIND = P4kKind.STARMAP_OBJECT;

  /** The report column of the folded storage registration. */
  private static final String STORAGE = "storage";

  /** The report column of the storage-inventory link. */
  private static final String STORAGE_INVENTORY_ID = "storage_inventory_id";

  /** The column of the record path. */
  private static final String RECORD_PATH = "record_path";

  /** The column of the English name. */
  private static final String NAME = "name";

  /** The column of the English description. */
  private static final String DESCRIPTION = "description";

  /** The column of the German description. */
  private static final String DESCRIPTION_DE = "description_de";

  private final StarmapObjectRepository repository;

  /**
   * Reconciles every starmap object; a GUID the catalogue repeats is read once.
   *
   * @param records the catalogue's starmap objects
   * @param storageStated whether the catalogue states the storage registrations completely, so an
   *     object it lists without one is unregistered
   * @param context the run
   * @return the tree after the run, stored objects included
   */
  @NotNull
  public P4kStarmapTree reconcile(
      @NotNull List<P4kStarmapObjectDto> records,
      boolean storageStated,
      @NotNull P4kImportContext context) {
    Map<UUID, StarmapObject> byGuid = new HashMap<>();
    Map<UUID, UUID> guidById = new HashMap<>();
    for (StarmapObject stored : repository.findAll()) {
      byGuid.put(stored.getP4kUuid(), stored);
      guidById.put(stored.getId(), stored.getP4kUuid());
    }
    Map<UUID, UUID> parents = new HashMap<>();
    byGuid.values().stream()
        .filter(o -> o.getParentId() != null && guidById.containsKey(o.getParentId()))
        .forEach(o -> parents.put(o.getP4kUuid(), guidById.get(o.getParentId())));
    Map<UUID, Pending> run = new LinkedHashMap<>();
    for (P4kStarmapObjectDto record : records) {
      UUID guid = record.parsedGuid();
      if (guid == null || run.containsKey(guid)) {
        continue;
      }
      Pending pending = write(record, guid, byGuid, storageStated, context);
      if (pending != null) {
        run.put(guid, pending);
        reportUnknownShipSize(record, context);
      }
    }
    Map<UUID, StarmapMatchFacts> facts = new HashMap<>();
    run.forEach((guid, pending) -> {
      linkParent(pending, guid, byGuid, parents, context);
      facts.put(
          guid,
          StarmapMatchFacts.after(
              pending.row(),
              pending.record(),
              parents.containsKey(guid),
              pending.writer() == null));
      if (storageStated) {
        linkStorageInventory(pending, byGuid, guidById, context);
      }
      context.stamp(KIND, pending.record(), pending.row(), guid);
      if (context.isApply()) {
        attest(pending, byGuid, storageStated);
      }
      if (pending.writer() != null) {
        context.getReport().matched(KIND, pending.writer().isChanged());
      }
    });
    return P4kStarmapTree.of(byGuid, parents, facts);
  }

  /**
   * Writes one record onto its stored object, or adds the object.
   *
   * @param record the record
   * @param guid its GUID
   * @param byGuid every object by GUID, extended by an added one
   * @param storageStated whether the catalogue states the storage registrations completely
   * @param context the run
   * @return the object and, for a matched one, the writer that logged its changes; {@code null} for
   *     a new object the table does not hold, which is reported unmatched
   */
  @Nullable
  private Pending write(
      @NotNull P4kStarmapObjectDto record,
      @NotNull UUID guid,
      @NotNull Map<UUID, StarmapObject> byGuid,
      boolean storageStated,
      @NotNull P4kImportContext context) {
    StarmapObject row = byGuid.get(guid);
    if (row == null) {
      row = new StarmapObject();
      row.setP4kUuid(guid);
      copy(record, row);
      if (storageStated) {
        writeStorage(row, record.storage().value());
      }
      if (!P4kNewRows.admit(KIND, record, row, context)) {
        context.getReport().unmatched(KIND, record);
        return null;
      }
      byGuid.put(guid, row);
      context.getReport().added(KIND, record);
      P4kStarmapFacts.FACTS
          .unreadable(record, row)
          .forEach(column -> context.getReport().unreadable(KIND, record, column));
      if (storageStated) {
        context.getReport().ifUnreadable(KIND, record, STORAGE, record.storage());
      }
      reportTexts(record, context);
      if (context.isApply()) {
        repository.save(row);
      }
      return new Pending(record, row, null);
    }
    StarmapObject target = row;
    P4kRowWriter writer = new P4kRowWriter(context, KIND, record);
    writer.leadKey(
        P4kRowKey.CLASS_NAME,
        P4kReportColumns.CLASS_NAME,
        target,
        StarmapObject::getClassName,
        record.className(),
        target::setClassName);
    writer.leadKey(
        P4kRowKey.RECORD_PATH,
        RECORD_PATH,
        target,
        StarmapObject::getRecordPath,
        record.recordPath(),
        target::setRecordPath);
    P4kStarmapFacts.FACTS.mirror(record, target, writer);
    writer.leadGameText(
        NAME, target.getName(), P4kLocalisedText.enOf(record.name()), target::setName);
    writer.leadGameText(
        P4kReportColumns.NAME_DE,
        target.getNameDe(),
        P4kFields.germanName(record.name()),
        target::setNameDe);
    writer.leadGameText(
        DESCRIPTION,
        target.getDescription(),
        P4kStarmapFacts.descriptionEn(record),
        target::setDescription);
    writer.leadGameText(
        DESCRIPTION_DE,
        target.getDescriptionDe(),
        P4kStarmapFacts.descriptionDe(record),
        target::setDescriptionDe);
    if (storageStated) {
      writer.mirrorSourced(
          STORAGE,
          storageOf(target),
          record.storage(),
          storage -> writeStorage(target, storage),
          P4kStorageRegistration::label);
    }
    reportTexts(record, context);
    return new Pending(record, target, writer);
  }

  private static void reportTexts(
      @NotNull P4kStarmapObjectDto record, @NotNull P4kImportContext context) {
    context.getReport().ifUnreadable(KIND, record, NAME, record.name());
    context.getReport().ifUnreadable(KIND, record, DESCRIPTION, record.profile().description());
  }

  /**
   * Reports a size code of a jump gate the Basetool does not know (REQ-P4K-003).
   *
   * @param record the record
   * @param context the run
   */
  private static void reportUnknownShipSize(
      @NotNull P4kStarmapObjectDto record, @NotNull P4kImportContext context) {
    String code = P4kStarmapFacts.unknownShipSize(record);
    if (code != null) {
      context.getReport().unknownValue(KIND, record, "largestShipSizeCode", code);
    }
  }

  /**
   * Links an object of the run to the object whose storage it uses, logging a changed link of a
   * matched one by the target's GUID.
   *
   * @param pending the object of the run
   * @param byGuid every object by GUID
   * @param guidById the GUID of every stored object by its id
   * @param context the run
   */
  private static void linkStorageInventory(
      @NotNull Pending pending,
      @NotNull Map<UUID, StarmapObject> byGuid,
      @NotNull Map<UUID, UUID> guidById,
      @NotNull P4kImportContext context) {
    if (keepsLink(
        pending, pending.record().storageInventoryGuid(), STORAGE_INVENTORY_ID, context)) {
      return;
    }
    UUID incoming = pending.record().parsedStorageInventoryGuid();
    StarmapObject inventory = resolve(incoming, byGuid);
    UUID inventoryGuid = inventory == null ? null : incoming;
    StarmapObject row = pending.row();
    if (pending.writer() == null) {
      if (context.isApply()) {
        row.setStorageInventoryId(idOf(inventory));
      }
      return;
    }
    UUID currentId = row.getStorageInventoryId();
    UUID current = currentId == null ? null : guidById.get(currentId);
    pending
        .writer()
        .mirror(
            STORAGE_INVENTORY_ID,
            current,
            inventoryGuid,
            _ -> row.setStorageInventoryId(idOf(inventory)));
  }

  /**
   * Tells whether an object keeps the target of a link, and reports a link the catalogue cannot
   * read.
   *
   * @param pending the object of the run
   * @param stated the GUID of the target the record states
   * @param column the link's column
   * @param context the run
   * @return whether the stored target outlives the record
   */
  private static boolean keepsLink(
      @NotNull Pending pending,
      @NotNull P4kSourced<String> stated,
      @NotNull String column,
      @NotNull P4kImportContext context) {
    context.getReport().ifUnreadable(KIND, pending.record(), column, stated);
    return stated.keepsStored();
  }

  /**
   * Reads the storage registration an object holds.
   *
   * @param row the object
   * @return its registration, or {@code null} when it holds none
   */
  @Nullable
  private static P4kStorageRegistration storageOf(@NotNull StarmapObject row) {
    Integer slots = row.getStorageSlots();
    return slots == null
        ? null
        : new P4kStorageRegistration(
            slots,
            row.getStorageVisibleToPlayer(),
            row.getStorageLawful(),
            row.getStorageImpoundLocation());
  }

  /**
   * Writes a storage registration onto an object, clearing its columns for none.
   *
   * @param row the object
   * @param storage the registration, or {@code null} for an unregistered object
   */
  private static void writeStorage(
      @NotNull StarmapObject row, @Nullable P4kStorageRegistration storage) {
    row.setStorageSlots(storage == null ? null : storage.slots());
    row.setStorageVisibleToPlayer(storage == null ? null : storage.visibleToPlayer());
    row.setStorageLawful(storage == null ? null : storage.lawful());
    row.setStorageImpoundLocation(storage == null ? null : storage.impoundLocation());
  }

  /**
   * Sets the parent of an object from the run, logging a changed parent of a matched one; a parent
   * the catalogue cannot read or does not tell about leaves the stored one.
   *
   * @param pending the object of the run
   * @param guid its GUID
   * @param byGuid every object by GUID
   * @param parents every parent GUID by object GUID, updated
   * @param context the run
   */
  private static void linkParent(
      @NotNull Pending pending,
      @NotNull UUID guid,
      @NotNull Map<UUID, StarmapObject> byGuid,
      @NotNull Map<UUID, UUID> parents,
      @NotNull P4kImportContext context) {
    if (keepsLink(pending, pending.record().parentGuid(), P4kReportColumns.PARENT_ID, context)) {
      return;
    }
    UUID incoming = pending.record().parsedParentGuid();
    StarmapObject parent = resolve(incoming, byGuid);
    UUID parentGuid = parent == null ? null : incoming;
    UUID current = parents.get(guid);
    if (parentGuid == null) {
      parents.remove(guid);
    } else {
      parents.put(guid, parentGuid);
    }
    StarmapObject row = pending.row();
    if (pending.writer() == null) {
      if (context.isApply()) {
        row.setParentId(idOf(parent));
      }
      return;
    }
    pending
        .writer()
        .mirror(
            P4kReportColumns.PARENT_ID, current, parentGuid, _ -> row.setParentId(idOf(parent)));
  }

  /**
   * Attests the origin of each column that holds the value the record states for it, and removes
   * the attestation of each that holds another (REQ-P4K-085). A storage registration the catalogue
   * does not state completely is not stated, so its columns lose their attestation.
   *
   * @param pending the object of the run, after the run's writes
   * @param byGuid every object by GUID
   * @param storageStated whether the catalogue states the storage registrations completely
   */
  private static void attest(
      @NotNull Pending pending, @NotNull Map<UUID, StarmapObject> byGuid, boolean storageStated) {
    P4kStarmapObjectDto record = pending.record();
    StarmapObject row = pending.row();
    P4kValueOrigin identity = record.identityOrigin();
    P4kValueOrigin name = P4kLocalisedText.originOf(record.name());
    P4kValueOrigin description = P4kLocalisedText.originOf(record.profile().description());
    P4kSourced<P4kStorageRegistration> storage =
        storageStated ? record.storage() : P4kSourced.absent();
    P4kStorageRegistration registration = storage.value();
    UUID inventoryId =
        storageStated ? idOf(resolve(record.parsedStorageInventoryGuid(), byGuid)) : null;
    row.setP4kValueOrigins(
        P4kStarmapFacts.FACTS
            .attest(row.getP4kValueOrigins(), record, row)
            .confirm(P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), identity)
            .confirm(RECORD_PATH, row.getRecordPath(), record.recordPath(), identity)
            .confirm(NAME, row.getName(), P4kLocalisedText.enOf(record.name()), name)
            .confirm(
                P4kReportColumns.NAME_DE,
                row.getNameDe(),
                P4kFields.germanName(record.name()),
                name)
            .confirm(
                DESCRIPTION,
                row.getDescription(),
                P4kStarmapFacts.descriptionEn(record),
                description)
            .confirm(
                DESCRIPTION_DE,
                row.getDescriptionDe(),
                P4kStarmapFacts.descriptionDe(record),
                description)
            .confirm(
                P4kReportColumns.PARENT_ID,
                row.getParentId(),
                idOf(resolve(record.parsedParentGuid(), byGuid)),
                record.parentGuid().origin())
            .confirm(
                "storage_slots",
                row.getStorageSlots(),
                registration == null ? null : registration.slots(),
                storage.origin())
            .confirm(
                "storage_visible_to_player",
                row.getStorageVisibleToPlayer(),
                registration == null ? null : registration.visibleToPlayer(),
                storage.origin())
            .confirm(
                "storage_lawful",
                row.getStorageLawful(),
                registration == null ? null : registration.lawful(),
                storage.origin())
            .confirm(
                "storage_impound_location",
                row.getStorageImpoundLocation(),
                registration == null ? null : registration.impoundLocation(),
                storage.origin())
            .confirm(
                STORAGE_INVENTORY_ID,
                row.getStorageInventoryId(),
                inventoryId,
                record.storageInventoryGuid().origin()));
  }

  /**
   * Finds an object of the run or the store by GUID.
   *
   * @param guid the GUID, or {@code null}
   * @param byGuid every object by GUID
   * @return the object, or {@code null} when the GUID is absent or names none
   */
  @Nullable
  private static StarmapObject resolve(
      @Nullable UUID guid, @NotNull Map<UUID, StarmapObject> byGuid) {
    return guid == null ? null : byGuid.get(guid);
  }

  /**
   * Returns the id of an object.
   *
   * @param object the object, or {@code null}
   * @return its id, or {@code null}
   */
  @Nullable
  private static UUID idOf(@Nullable StarmapObject object) {
    return object == null ? null : object.getId();
  }

  /**
   * Copies a record's values onto an added object.
   *
   * @param record the record
   * @param row the added object
   */
  private static void copy(@NotNull P4kStarmapObjectDto record, @NotNull StarmapObject row) {
    row.setClassName(record.className());
    row.setRecordPath(record.recordPath());
    row.setName(P4kLocalisedText.enOf(record.name()));
    row.setNameDe(P4kFields.germanName(record.name()));
    row.setDescription(P4kStarmapFacts.descriptionEn(record));
    row.setDescriptionDe(P4kStarmapFacts.descriptionDe(record));
    P4kStarmapFacts.FACTS.copy(record, row);
  }

  /**
   * An object of the run.
   *
   * @param record the record
   * @param row the stored or added object
   * @param writer the writer of a matched object, {@code null} for an added one
   */
  private record Pending(
      @NotNull P4kStarmapObjectDto record,
      @NotNull StarmapObject row,
      @Nullable P4kRowWriter writer) {}
}
