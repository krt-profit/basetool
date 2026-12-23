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

  /** The column of the type's name. */
  private static final String TYPE = "type";

  /** The column of the placing star system. */
  private static final String STAR_SYSTEM = "star_system";

  /** The column of the Record's starmap flag. */
  private static final String HIDE_IN_STARMAP = "hide_in_starmap";

  /** The column of the English name. */
  private static final String NAME = "name";

  /** The column of the English description. */
  private static final String DESCRIPTION = "description";

  /** The column of the German description. */
  private static final String DESCRIPTION_DE = "description_de";

  /** The columns of the position's coordinates, by axis. */
  private static final List<String> POSITION = List.of("position_x", "position_y", "position_z");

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
      run.put(guid, write(record, guid, byGuid, storageStated, context));
      reportUnknownShipSize(record, context);
    }
    run.forEach((guid, pending) -> {
      linkParent(pending, guid, byGuid, parents, context);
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
    return new P4kStarmapTree(byGuid, parents);
  }

  /**
   * Writes one record onto its stored object, or adds the object.
   *
   * @param record the record
   * @param guid its GUID
   * @param byGuid every object by GUID, extended by an added one
   * @param storageStated whether the catalogue states the storage registrations completely
   * @param context the run
   * @return the object and, for a matched one, the writer that logged its changes
   */
  @NotNull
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
      byGuid.put(guid, row);
      context.getReport().added(KIND, record);
      if (context.isApply()) {
        repository.save(row);
      }
      return new Pending(record, row, null);
    }
    StarmapObject target = row;
    P4kRowWriter writer = new P4kRowWriter(context, KIND, record);
    writer.mirror(
        P4kReportColumns.CLASS_NAME,
        target.getClassName(),
        record.className(),
        target::setClassName);
    writer.mirror(RECORD_PATH, target.getRecordPath(), record.recordPath(), target::setRecordPath);
    writer.mirror(TYPE, target.getType(), record.type().value(), target::setType);
    writer.mirror(
        STAR_SYSTEM, target.getStarSystem(), record.system().value(), target::setStarSystem);
    writer.mirror(
        HIDE_IN_STARMAP,
        target.getHideInStarmap(),
        record.hideInStarmap().value(),
        target::setHideInStarmap);
    writer.mirror(
        POSITION.get(0), target.getPositionX(), record.coordinate(0), target::setPositionX);
    writer.mirror(
        POSITION.get(1), target.getPositionY(), record.coordinate(1), target::setPositionY);
    writer.mirror(
        POSITION.get(2), target.getPositionZ(), record.coordinate(2), target::setPositionZ);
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
    P4kStarmapFacts.FACTS.mirror(record, target, writer);
    if (storageStated) {
      writer.mirror(
          STORAGE,
          storageOf(target),
          record.storage().value(),
          storage -> writeStorage(target, storage),
          P4kStorageRegistration::label);
    }
    return new Pending(record, target, writer);
  }

  /**
   * Reports a size code of a jump gate the Basetool does not know (REQ-P4K-003).
   *
   * @param record the record
   * @param context the run
   */
  private static void reportUnknownShipSize(
      @NotNull P4kStarmapObjectDto record, @NotNull P4kImportContext context) {
    String code = record.largestShipSizeCode().value();
    if (code != null && P4kStarmapFacts.largestShipSize(record).value() == null) {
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
   * Sets the parent of an object from the run, logging a changed parent of a matched one.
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
    P4kValueOrigin position = record.position().origin();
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
            .confirm(TYPE, row.getType(), record.type().value(), record.type().origin())
            .confirm(
                STAR_SYSTEM, row.getStarSystem(), record.system().value(), record.system().origin())
            .confirm(
                HIDE_IN_STARMAP,
                row.getHideInStarmap(),
                record.hideInStarmap().value(),
                record.hideInStarmap().origin())
            .confirm(POSITION.get(0), row.getPositionX(), record.coordinate(0), position)
            .confirm(POSITION.get(1), row.getPositionY(), record.coordinate(1), position)
            .confirm(POSITION.get(2), row.getPositionZ(), record.coordinate(2), position)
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
    row.setType(record.type().value());
    row.setStarSystem(record.system().value());
    row.setHideInStarmap(record.hideInStarmap().value());
    row.setPositionX(record.coordinate(0));
    row.setPositionY(record.coordinate(1));
    row.setPositionZ(record.coordinate(2));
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
