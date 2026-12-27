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
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoMount;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kVehicleKind;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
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
import org.springframework.stereotype.Component;

/**
 * Reconciles the catalogue's {@code ships} with {@code ship_type}: match (REQ-P4K-007, the class
 * name step includes the UEX alias of REQ-DATA-026), write the base data the catalogue leads
 * (REQ-P4K-031), fill the descriptions where empty, stamp, create a playable unmatched ship behind
 * the run's checkbox (REQ-P4K-009), keep the variant groups (REQ-P4K-032), cross-check the store
 * slugs, and settle the ship cases an APPLY no longer finds; a ship a stored ship type already
 * stands for is covered (REQ-P4K-050), and a second row of a record's ship is merged into the row
 * of its GUID first (REQ-P4K-053).
 */
@Component
@RequiredArgsConstructor
public class P4kShipReconciler {

  /** The catalogue field holding a ship's playability. */
  private static final String PLAYABILITY = "playability";

  /** The catalogue field holding a ship's vehicle kind. */
  private static final String VEHICLE_KIND = "vehicleKind";

  /** The path of a cargo grid's purpose, for the report of an unknown one. */
  private static final String CARGO_PURPOSE = "cargo.mounts.purpose";

  /** The cargo grids a ship mounts, for the report of a list that cannot be read. */
  private static final String CARGO_MOUNTS = "cargo.mounts";

  /** The prefix an unreadable value of a ship's power pools is reported under. */
  private static final String POWER_POOLS = "powerPools.";

  /** The reasons of the ship cases a run settles itself. */
  private static final List<P4kReviewReason> SETTLED_REASONS =
      List.of(
          P4kReviewReason.GUID_CONFLICT,
          P4kReviewReason.UNCLEAR_PLAYABILITY,
          P4kReviewReason.SEEDED_NOT_CREATABLE);

  private final ShipTypeRepository shipTypeRepository;
  private final P4kShipBaseData baseData;
  private final P4kShipVariants variants;
  private final P4kShipBaseRepairs baseRepairs;
  private final P4kShipStoreSlugCheck storeSlugCheck;
  private final P4kManufacturerReconciler manufacturerReconciler;
  private final P4kShipClassAliases classAliases;
  private final P4kRunResolvedCases resolvedCases;
  private final P4kSeededShipRetirement seededRetirement;
  private final P4kShipTwins twins;
  private final ShipTypeRsiIdentityRepository rsiIdentities;

  /**
   * Reconciles every ship, then the variant groups and the store slugs; the manufacturers must be
   * reconciled first.
   *
   * @param catalogue the catalogue
   * @param loadouts the repeatable loadout stream
   * @param context the run
   * @return the repairs that can finish after paint and loadout reconciliation
   */
  List<P4kShipBaseRepairs.Repair> reconcile(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kLoadoutReconciler.LoadoutStream loadouts,
      @NotNull P4kImportContext context) {
    context.indexShipBrands(P4kShipBrands.of(catalogue.manufacturers(), context));
    List<ShipType> found = shipTypeRepository.findAll();
    P4kSeededShipRetirement.Retirement retirement = seededRetirement.plan(found, catalogue.ships());
    List<P4kShipTwins.Twin> twinRows =
        twins.find(
            found,
            context.getShips().manufacturerWords(found),
            catalogue.ships(),
            catalogue.head().isComplete(P4kKind.SHIP),
            retirement.ids());
    twins.lockBeforeMerging(twinRows, context);
    Set<UUID> retired = seededRetirement.retire(retirement, found, context);
    Set<UUID> twinIds =
        twinRows.stream()
            .map(twin -> Objects.requireNonNull(twin.row().getId()))
            .collect(Collectors.toUnmodifiableSet());
    List<ShipType> candidates = withoutRows(found, twinIds);
    Map<String, List<ShipType>> aliased = classAliases.byClassName(candidates);
    List<P4kShipBaseRepairs.Repair> repairs =
        baseRepairs.eligible(catalogue, loadouts, candidates, aliased, retired, context);
    Map<UUID, UUID> moves =
        repairs.stream()
            .collect(
                Collectors.toMap(
                    repair -> Objects.requireNonNull(repair.row().getId()),
                    P4kShipBaseRepairs.Repair::baseGuid,
                    (first, _) -> first));
    Set<UUID> repairRows = moves.keySet();
    List<ShipType> all = withoutRows(found, twins.merge(twinRows, moves, context));
    List<ShipType> stored = withoutRows(all, repairRows);
    Function<ShipType, UUID> p4kUuid = context.p4kUuids(P4kKind.SHIP);
    Function<ShipType, String> name = context.keys(P4kKind.SHIP, P4kRowKey.NAME, ShipType::getName);
    P4kRowIndex<ShipType> rows =
        new P4kRowIndex<>(
            stored,
            p4kUuid,
            context.getShips()::wikiUuid,
            context.keys(P4kKind.SHIP, P4kRowKey.CLASS_NAME, ShipType::getClassName),
            name);
    context.indexShipRows(rows);
    repairs.forEach(repair -> repair(repair, rows, context));
    if (!repairRows.isEmpty()) {
      aliased.replaceAll((_, matches) -> withoutRows(matches, repairRows));
    }
    P4kShipCoverage coverage =
        P4kShipCoverage.of(
            catalogue.ships(),
            p4kUuid,
            name,
            P4kShipRsiBinding.of(
                catalogue.shipStoreSlugs(),
                context.getShips().settled(rsiIdentities.findAll()),
                stored));
    P4kRowMatcher<ShipType> matcher =
        new P4kRowMatcher<>(
            P4kKind.SHIP,
            rows::byP4kUuid,
            rows::byWikiUuid,
            context.getShips()::wikiUuid,
            P4kReportColumns.EXTERNAL_UUID,
            className -> P4kShipClassAliases.classMatches(rows, aliased, className),
            rows::byName,
            ShipType::isP4kSeeded,
            coverage);
    Set<UUID> bases =
        repairs.stream()
            .map(P4kShipBaseRepairs.Repair::baseGuid)
            .collect(Collectors.toUnmodifiableSet());
    Map<UUID, P4kShipDto> superseded = P4kShipGoldStandard.supersededBy(catalogue.ships());
    for (P4kShipDto ship : catalogue.ships()) {
      UUID guid = ship.parsedGuid();
      if (guid != null && bases.contains(guid)) {
        continue;
      }
      if (guid != null && isSupersededAndHeld(guid, superseded, rows)) {
        context.getReport().covered(P4kKind.SHIP, ship);
        continue;
      }
      context.getReport().ifUnreadable(P4kKind.SHIP, ship, PLAYABILITY, ship.playability());
      String rawPlayability = ship.playability().value();
      P4kShipPlayability playability = P4kClosedSet.parse(P4kShipPlayability.class, rawPlayability);
      if (rawPlayability != null && playability == null) {
        context.getReport().unknownValue(P4kKind.SHIP, ship, PLAYABILITY, rawPlayability);
      }
      String rawVehicleKind = ship.vehicleKind().value();
      if (rawVehicleKind != null
          && P4kClosedSet.parse(P4kVehicleKind.class, rawVehicleKind) == null) {
        context.getReport().unknownValue(P4kKind.SHIP, ship, VEHICLE_KIND, rawVehicleKind);
      }
      reportCargoPurposes(ship, context);
      reportPowerPools(ship, context);
      P4kSeeding seeding = P4kSeeding.forShip(playability);
      matcher.reconcile(
          ship,
          ship.className(),
          ship.nameEn(),
          seeding == P4kSeeding.CREATE
              || !P4kSeeding.isTold(P4kShipPlayability.class, ship.playability()),
          context,
          rows,
          (row, _) -> enrich(row, ship, context),
          unmatchedGuid -> unmatched(ship, unmatchedGuid, seeding, context));
    }
    if (context.isApply()) {
      repairs.forEach(repair -> rows.add(repair.row()));
    }
    variants.write(catalogue.ships(), catalogue.head(), context);
    storeSlugCheck.check(catalogue.shipStoreSlugs(), context);
    if (context.isApply()) {
      settleCases(catalogue, context);
    }
    return repairs;
  }

  /**
   * Reports each purpose of the ship's cargo grids the import does not know, once per value.
   *
   * @param ship the record
   * @param context the run
   */
  private static void reportCargoPurposes(
      @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    P4kSourced<List<P4kCargoMount>> mounts = ship.cargo().mounts();
    context.getReport().ifUnreadable(P4kKind.SHIP, ship, CARGO_MOUNTS, mounts);
    Objects.requireNonNullElse(mounts.readable(), List.<P4kCargoMount>of()).stream()
        .filter(mount -> mount.knownPurpose() == null)
        .map(mount -> mount.purpose().value())
        .filter(Objects::nonNull)
        .distinct()
        .forEach(raw -> context.getReport().unknownValue(P4kKind.SHIP, ship, CARGO_PURPOSE, raw));
  }

  /**
   * Reports each value of a ship's power pools the import cannot read.
   *
   * @param ship the record
   * @param context the run
   */
  private static void reportPowerPools(
      @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    if (ship.powerPools() != null) {
      ship.powerPools().unreadable().stream()
          .sorted()
          .forEach(path -> context.getReport().unreadable(P4kKind.SHIP, ship, POWER_POOLS + path));
    }
  }

  /**
   * Tells whether a record is superseded by a {@code _GS} record a row holds, while no row holds
   * the record itself; such a record is covered (REQ-P4K-053).
   *
   * @param guid the record's GUID
   * @param superseded the superseding records by the GUID they supersede
   * @param rows the stored ship types
   * @return whether the record needs neither a row nor a case
   */
  private static boolean isSupersededAndHeld(
      @NotNull UUID guid,
      @NotNull Map<UUID, P4kShipDto> superseded,
      @NotNull P4kRowIndex<ShipType> rows) {
    P4kShipDto successor = superseded.get(guid);
    UUID successorGuid = successor == null ? null : successor.parsedGuid();
    return successorGuid != null
        && rows.byP4kUuid(guid).isEmpty()
        && rows.byP4kUuid(successorGuid).isPresent();
  }

  /**
   * Leaves some ship types out of a list.
   *
   * @param rows the ship types
   * @param left the ids to leave out
   * @return the ship types whose id is not among them, in their order
   */
  @NotNull
  private static List<ShipType> withoutRows(@NotNull List<ShipType> rows, @NotNull Set<UUID> left) {
    return left.isEmpty()
        ? rows
        : rows.stream().filter(row -> !left.contains(row.getId())).toList();
  }

  /**
   * Closes the open ship cases this run no longer finds and reopens those it finds again
   * (REQ-P4K-016, REQ-P4K-050); a partial ships kind settles only the GUIDs it lists.
   *
   * @param catalogue the catalogue
   * @param context the run
   */
  private void settleCases(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    resolvedCases.settleRun(
        P4kKind.SHIP,
        SETTLED_REASONS,
        catalogue.ships(),
        catalogue.head().isComplete(P4kKind.SHIP),
        context);
  }

  /**
   * Writes the base with the same fact writer used for an ordinary matched ship and moves the row
   * to the base's GUID; a game UUID that was the GUID the row leaves moves with it (REQ-P4K-051).
   *
   * @param repair the approved repair
   * @param rows the stored ship types, without the rows this run moves
   * @param context the run
   */
  private void repair(
      @NotNull P4kShipBaseRepairs.Repair repair,
      @NotNull P4kRowIndex<ShipType> rows,
      @NotNull P4kImportContext context) {
    ShipType row = repair.row();
    P4kShipDto base = repair.base();
    UUID guid = repair.baseGuid();
    final UUID oldGuid = Objects.requireNonNull(row.getP4kUuid());
    if (!context.claim(P4kKind.SHIP, Objects.requireNonNull(row.getId()), guid)) {
      throw new IllegalStateException("A ship repair collided with another source record.");
    }
    enrich(row, base, context);
    context.stamp(P4kKind.SHIP, base, row, guid);
    context
        .getReport()
        .changed(
            P4kKind.SHIP, base, P4kReportColumns.P4K_UUID, oldGuid.toString(), guid.toString());
    if (oldGuid.equals(context.getShips().wikiUuid(row)) && rows.byWikiUuid(guid).isEmpty()) {
      if (context.isApply()) {
        row.setExternalUuid(guid);
      }
      context
          .getReport()
          .changed(
              P4kKind.SHIP,
              base,
              P4kReportColumns.EXTERNAL_UUID,
              oldGuid.toString(),
              guid.toString());
    }
    context.getReport().matched(P4kKind.SHIP, true);
  }

  /**
   * Writes the led base data, fills the empty descriptions and refreshes the name key; an APPLY
   * then attests the origins of the written columns (REQ-P4K-085).
   *
   * @param row the matched ship
   * @param ship the record
   * @param context the run
   * @return whether a field changes
   */
  private boolean enrich(
      @NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    P4kRowWriter writer = new P4kRowWriter(context, P4kKind.SHIP, ship);
    baseData.lead(row, ship, writer, context);
    writer.lead(
        P4kReportColumns.NAME_DE,
        row.getNameDe(),
        P4kFields.germanName(ship.name()),
        row::setNameDe);
    writer.fillGameText(
        "description_en",
        row.getDescriptionEn(),
        P4kLocalisedText.enOf(ship.description()),
        row::setDescriptionEn);
    writer.fillGameText(
        "description_de",
        row.getDescriptionDe(),
        P4kLocalisedText.deOf(ship.description()),
        row::setDescriptionDe);
    writer.nameKey(row.getNameKey(), P4kLocalisedText.keyOf(ship.name()), row::setNameKey);
    if (context.isApply()) {
      attest(row, ship, context);
    }
    return writer.isChanged();
  }

  /**
   * Attests the origin of each column the import writes that holds the value the record states for
   * it, and removes the attestation of each that holds another (REQ-P4K-085).
   *
   * @param row the ship after the run's writes
   * @param ship the record
   * @param context the run
   */
  private static void attest(
      @NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    P4kShipBaseData.attest(row, ship, context);
    P4kLocalisedText name = ship.name();
    P4kValueOrigin nameOrigin = P4kLocalisedText.originOf(name);
    P4kLocalisedText description = ship.description();
    P4kValueOrigin descriptionOrigin = P4kLocalisedText.originOf(description);
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.NAME_DE, row.getNameDe(), P4kFields.germanName(name), nameOrigin)
            .confirm(
                "description_en",
                row.getDescriptionEn(),
                StringNormalization.blankToNull(P4kLocalisedText.enOf(description)),
                descriptionOrigin)
            .confirm(
                "description_de",
                row.getDescriptionDe(),
                StringNormalization.blankToNull(P4kLocalisedText.deOf(description)),
                descriptionOrigin)
            .confirm(
                "name_key",
                row.getNameKey(),
                P4kFields.storedNameKey(P4kLocalisedText.keyOf(name)),
                nameOrigin));
  }

  /**
   * Creates an unmatched ship when the run's checkbox and the seeding rule allow it and its name is
   * free, else reports it unmatched, with a name the catalogue cannot give. A preview keeps the
   * unsaved row for the rest of its run.
   *
   * @param ship the record
   * @param guid the record's GUID, or {@code null}
   * @param seeding the seeding rule's decision
   * @param context the run
   */
  private void unmatched(
      @NotNull P4kShipDto ship,
      @Nullable UUID guid,
      @NotNull P4kSeeding seeding,
      @NotNull P4kImportContext context) {
    if (guid == null || !context.isCreateItemsAndShips() || seeding != P4kSeeding.CREATE) {
      seeding.notCreated(P4kKind.SHIP, ship, guid, context);
      return;
    }
    String name = StringNormalization.blankToNull(ship.nameEn());
    if (name == null
        || context.isRepeatedName(P4kKind.SHIP, name)
        || !context.shipRows().byName(name.strip()).isEmpty()) {
      context.getReport().ifUnreadable(P4kKind.SHIP, ship, P4kReportColumns.NAME, ship.name());
      context.getReport().unmatched(P4kKind.SHIP, ship);
      return;
    }
    ShipType row = newRow(ship, name.strip());
    if (!P4kNewRows.admit(P4kKind.SHIP, ship, row, context)) {
      context.getReport().unmatched(P4kKind.SHIP, ship);
      return;
    }
    manufacturerReconciler.seed(ship.manufacturerGuid().value(), context);
    row.setManufacturer(context.shipManufacturer(ship).value());
    attest(row, ship, context);
    context.stamp(P4kKind.SHIP, ship, row, guid);
    context.getReleasedNames().take(P4kKind.SHIP, name.strip(), shipTypeRepository::flush);
    context.shipRows().add(context.isApply() ? shipTypeRepository.save(row) : row);
    context.getReport().added(P4kKind.SHIP, ship);
    baseData.reportUnreadable(ship, context);
  }

  /**
   * Builds the row of a ship the run creates.
   *
   * @param ship the record
   * @param name the ship's name
   * @return the row without its manufacturer, neither stamped nor saved
   */
  @NotNull
  private ShipType newRow(@NotNull P4kShipDto ship, @NotNull String name) {
    ShipType row = new ShipType();
    row.setName(name);
    row.setNameDe(P4kFields.germanName(ship.name()));
    row.setClassName(StringNormalization.blankToNull(ship.className()));
    row.setDescriptionEn(
        StringNormalization.blankToNull(P4kLocalisedText.enOf(ship.description())));
    row.setDescriptionDe(
        StringNormalization.blankToNull(P4kLocalisedText.deOf(ship.description())));
    baseData.seed(row, ship);
    row.setSourceSystems(GameItemSourceSystem.P4K);
    row.setNameKey(P4kFields.storedNameKey(P4kLocalisedText.keyOf(ship.name())));
    return row;
  }
}
