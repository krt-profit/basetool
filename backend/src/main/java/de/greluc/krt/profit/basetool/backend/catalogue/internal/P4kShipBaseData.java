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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFuel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipInsurance;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kVehicleKind;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Writes the ship base data the P4K catalogue leads (REQ-P4K-031, ADR-0341): class name,
 * manufacturer, name, crew size ({@code crew_max}), role, career, mass, hull health ({@code
 * health}), size ({@code size_class}), vehicle kind, the vehicle's port tags ({@code
 * item_port_tags}, {@code required_item_tags}, REQ-P4K-102), the container sizes its cargo grids
 * take ({@code cargo_container_scu}, REQ-P4K-104), what its cargo grids hold by purpose ({@code
 * freight_scu}, {@code crafting_scu}, {@code mining_scu}) and together ({@code installed_scu}), its
 * power pools ({@code power_pools}, REQ-P4K-119), the fuel capacity its default loadout sums to
 * ({@code fuel_hydrogen}, {@code fuel_quantum}) and the insurance facts, plus the cargo ({@code
 * scu}), which is the complete freight and never the installed total. A {@code null} catalogue
 * value never clears a stored one, and one the catalogue cannot read is reported (REQ-P4K-003). An
 * APPLY attests the origin of each of these columns (REQ-P4K-085).
 */
@Component
@RequiredArgsConstructor
class P4kShipBaseData {

  /** The column of the cargo. */
  private static final String SCU = "scu";

  /** The column of the manufacturer. */
  private static final String MANUFACTURER = "manufacturer_id";

  /** The scale of {@code ship_type.scu}. */
  private static final int SCU_SCALE = 3;

  /** The digits the cargo columns hold in all. */
  private static final int SCU_PRECISION = 10;

  /** The {@code external_sync_report} aggregate of a ship disagreement. */
  private static final String AGGREGATE = "ship_type";

  private final SyncReportService syncReportService;
  private final ShipTypeRepository shipTypeRepository;

  /** Takes one led column; a method reference to a generic method implements it. */
  @FunctionalInterface
  private interface Sink {

    /**
     * Takes one led column.
     *
     * @param column the column
     * @param current the row's value
     * @param incoming the catalogue's value with its origin
     * @param setter writes the value
     * @param label renders a value for the report
     * @param <V> the value type
     */
    <V> void put(
        @NotNull String column,
        @Nullable V current,
        @NotNull P4kSourced<V> incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label);
  }

  /**
   * Writes the led columns of a matched ship, logging each change, lowers a minimum crew above the
   * crew size to it, and reports a cargo it keeps, a name it cannot take and what the catalogue
   * cannot read. A cargo that is only the former installed total goes with that total.
   *
   * @param row the matched ship
   * @param ship the record
   * @param writer the row's writer
   * @param context the run
   */
  void lead(
      @NotNull ShipType row,
      @NotNull P4kShipDto ship,
      @NotNull P4kRowWriter writer,
      @NotNull P4kImportContext context) {
    leadName(row, ship, writer, context);
    writer.leadKey(
        P4kRowKey.CLASS_NAME,
        P4kReportColumns.CLASS_NAME,
        row,
        ShipType::getClassName,
        StringNormalization.blankToNull(ship.className()),
        row::setClassName);
    Manufacturer manufacturer = context.shipManufacturer(ship).value();
    writer.lead(
        MANUFACTURER,
        context.getShips().manufacturer(row),
        manufacturer,
        row::setManufacturer,
        context.keys(P4kKind.MANUFACTURER, P4kRowKey.NAME, Manufacturer::getName));
    context.getShips().leadManufacturer(row, manufacturer);
    boolean outdatedTotal = isOutdatedInstalledTotal(row, ship);
    facts(row, ship, new Leading(writer));
    if (outdatedTotal) {
      writer.withdraw(SCU, row.getScu(), row::setScu, BigDecimal::toPlainString);
    }
    if (context.isApply()) {
      row.capCrewMinAtCrewMax();
    }
    reportOutsideFacts(ship, context);
    reportKeptCargo(row, ship, context);
  }

  /**
   * Whether the stored cargo is only the installed total the catalogue now replaces, on a ship
   * whose freight nobody has confirmed.
   *
   * @param row the matched ship before the run's writes
   * @param ship the record
   * @return {@code true} when the cargo would outlive the total that tells what it is
   */
  private static boolean isOutdatedInstalledTotal(@NotNull ShipType row, @NotNull P4kShipDto ship) {
    BigDecimal installed = inCargoScale(ship.cargo().installedScu()).value();
    return row.isScuInstalledTotal()
        && freight(ship).value() == null
        && installed != null
        && installed.compareTo(row.getInstalledScu()) != 0;
  }

  /**
   * Sets the led columns of a ship the run creates; the caller sets the name, class name and
   * manufacturer.
   *
   * @param row the new ship
   * @param ship the record
   */
  void seed(@NotNull ShipType row, @NotNull P4kShipDto ship) {
    facts(row, ship, P4kShipBaseData::setPresent);
  }

  /**
   * Reports the values of a ship the run creates that the catalogue states but cannot read, in a
   * preview as in an APPLY.
   *
   * @param ship the record
   * @param context the run
   */
  void reportUnreadable(@NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    facts(new ShipType(), ship, new Unreadable(ship, context));
    reportOutsideFacts(ship, context);
  }

  /**
   * Reports the texts and the manufacturer of a ship, which are no led facts, when the catalogue
   * cannot read them.
   *
   * @param ship the record
   * @param context the run
   */
  private static void reportOutsideFacts(
      @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    report.ifUnreadable(P4kKind.SHIP, ship, P4kReportColumns.NAME, ship.name());
    report.ifUnreadable(P4kKind.SHIP, ship, "description_en", ship.description());
    report.ifUnreadable(P4kKind.SHIP, ship, MANUFACTURER, ship.manufacturerGuid());
  }

  /**
   * Attests the origin of each column this class leads that holds the value the record states for
   * it, and removes the attestation of each that holds another (REQ-P4K-085); runs after the run's
   * writes.
   *
   * @param row the ship after the run's writes
   * @param ship the record
   * @param context the run, which resolves the ship's manufacturer
   */
  static void attest(
      @NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    P4kSourced<Manufacturer> manufacturer = context.shipManufacturer(ship);
    Attestation attestation =
        new Attestation(
            row.getP4kValueOrigins()
                .confirm(
                    "name", row.getName(), storedName(ship), P4kLocalisedText.originOf(ship.name()))
                .confirm(
                    P4kReportColumns.CLASS_NAME,
                    row.getClassName(),
                    StringNormalization.blankToNull(ship.className()),
                    ship.identityOrigin())
                .confirm(
                    MANUFACTURER,
                    row.getManufacturer(),
                    manufacturer.value(),
                    manufacturer.origin()));
    facts(row, ship, attestation);
    row.setP4kValueOrigins(attestation.origins);
  }

  /**
   * Checks that refreshing this row cannot leave a stored fact dependent on the variant source. A
   * stored description that differs from the base's stays, unless it is the variant's own text
   * (REQ-P4K-051).
   *
   * @param row the currently stamped ship
   * @param base the verified base record
   * @param variant the record the row holds, or {@code null} when it left the catalogue
   * @param context the current manufacturer mappings
   * @return whether the normal writer has sufficient base evidence
   */
  boolean canRefreshBase(
      @NotNull ShipType row,
      @NotNull P4kShipDto base,
      @Nullable P4kShipDto variant,
      @NotNull P4kImportContext context) {
    if ((row.getManufacturer() != null
            && context.manufacturer(base.manufacturerGuid().value()) == null)
        || (row.getNameDe() != null && P4kFields.germanName(base.name()) == null)
        || (row.getNameKey() != null
            && P4kFields.storedNameKey(P4kLocalisedText.keyOf(base.name())) == null)
        || (variant != null && holdsVariantText(row, base, variant))) {
      return false;
    }
    Integer oldCrew = row.getCrewMax();
    Integer baseCrew = base.crewSize().value();
    if (oldCrew != null
        && oldCrew.equals(row.getCrewMin())
        && baseCrew != null
        && baseCrew > oldCrew) {
      return false;
    }
    RefreshableFacts proof = new RefreshableFacts();
    facts(row, base, proof);
    return proof.complete;
  }

  /**
   * Checks whether a stored description is the variant's own text, which the fill-only writer would
   * keep once the row holds the base.
   *
   * @param row the currently stamped ship
   * @param base the verified base record
   * @param variant the record the row holds
   * @return whether the English or German description is the variant's text and not the base's
   */
  private static boolean holdsVariantText(
      @NotNull ShipType row, @NotNull P4kShipDto base, @NotNull P4kShipDto variant) {
    P4kLocalisedText own = variant.description();
    P4kLocalisedText next = base.description();
    return isVariantText(
            row.getDescriptionEn(), P4kLocalisedText.enOf(own), P4kLocalisedText.enOf(next))
        || isVariantText(
            row.getDescriptionDe(), P4kLocalisedText.deOf(own), P4kLocalisedText.deOf(next));
  }

  /**
   * Checks whether a stored text is the variant's text where that differs from the base's.
   *
   * @param stored the stored text
   * @param variantText the variant's text
   * @param baseText the base's text
   * @return whether the stored text equals the variant's text and not the base's
   */
  private static boolean isVariantText(
      @Nullable String stored, @Nullable String variantText, @Nullable String baseText) {
    return stored != null && stored.equals(variantText) && !stored.equals(baseText);
  }

  /** Records whether each populated fact has a replacement from the base. */
  private static final class RefreshableFacts implements Sink {

    private boolean complete = true;

    @Override
    public <V> void put(
        @NotNull String column,
        @Nullable V current,
        @NotNull P4kSourced<V> incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label) {
      if (current != null && incoming.value() == null) {
        complete = false;
      }
    }
  }

  /**
   * Writes each fact column the catalogue leads through the row's writer.
   *
   * @param writer the row's writer
   */
  private record Leading(@NotNull P4kRowWriter writer) implements Sink {

    @Override
    public <V> void put(
        @NotNull String column,
        @Nullable V current,
        @NotNull P4kSourced<V> incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label) {
      writer.leadSourced(column, current, incoming, setter, label);
    }
  }

  /**
   * Reports each fact column the catalogue states but cannot read.
   *
   * @param ship the record
   * @param context the run
   */
  private record Unreadable(@NotNull P4kShipDto ship, @NotNull P4kImportContext context)
      implements Sink {

    @Override
    public <V> void put(
        @NotNull String column,
        @Nullable V current,
        @NotNull P4kSourced<V> incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label) {
      if (incoming.gap() == P4kGap.UNREADABLE) {
        context.getReport().unreadable(P4kKind.SHIP, ship, column);
      }
    }
  }

  /** Attests each fact column that holds the catalogue's value and withdraws the others. */
  @AllArgsConstructor
  private static final class Attestation implements Sink {

    /** The row's origins with the columns taken so far. */
    @NotNull private P4kValueOrigins origins;

    @Override
    public <V> void put(
        @NotNull String column,
        @Nullable V current,
        @NotNull P4kSourced<V> incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label) {
      origins = origins.confirm(column, current, incoming.value(), incoming.origin());
    }
  }

  /**
   * Reads a record's vehicle kind.
   *
   * @param ship the record
   * @return the kind, or {@code null} when absent or unknown
   */
  @Nullable
  static ShipVehicleKind vehicleKind(@NotNull P4kShipDto ship) {
    return vehicleKind(ship.vehicleKind().value());
  }

  /**
   * Reads a vehicle kind as the catalogue writes it.
   *
   * @param raw the kind, or {@code null}
   * @return the kind, or {@code null} when absent or unknown
   */
  @Nullable
  private static ShipVehicleKind vehicleKind(@Nullable String raw) {
    P4kVehicleKind kind = P4kClosedSet.parse(P4kVehicleKind.class, raw);
    return kind == null ? null : kind.toShipVehicleKind();
  }

  /**
   * Hands the fact columns every ship shares to a sink; a record without insurance hands each
   * insurance column over without a value.
   *
   * @param row the ship
   * @param ship the record
   * @param sink takes one column
   */
  private static void facts(@NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull Sink sink) {
    sink.put("crew_max", row.getCrewMax(), ship.crewSize(), row::setCrewMax, String::valueOf);
    sink.put("role", row.getRole(), text(ship.role()), row::setRole, Function.identity());
    sink.put("career", row.getCareer(), text(ship.career()), row::setCareer, Function.identity());
    sink.put("mass", row.getMass(), ship.mass(), row::setMass, String::valueOf);
    sink.put("health", row.getHealth(), ship.hullHealth(), row::setHealth, String::valueOf);
    sink.put(
        "size_class",
        row.getSizeClass(),
        ship.size().resolve(P4kFields::nonNegative),
        row::setSizeClass,
        String::valueOf);
    sink.put(
        "vehicle_kind",
        row.getVehicleKind(),
        ship.vehicleKind().resolve(P4kShipBaseData::vehicleKind),
        row::setVehicleKind,
        Enum::name);
    sink.put(
        "item_port_tags",
        row.getItemPortTags(),
        ship.itemPortTags(),
        row::setItemPortTags,
        List::toString);
    sink.put(
        "required_item_tags",
        row.getRequiredItemTags(),
        ship.requiredItemTags(),
        row::setRequiredItemTags,
        List::toString);
    sink.put(
        "cargo_container_scu",
        row.getCargoContainerScu(),
        ship.cargoContainerScu(),
        row::setCargoContainerScu,
        List::toString);
    cargoFacts(row, ship, sink);
    sink.put(
        "power_pools",
        row.getPowerPools(),
        powerPools(ship),
        row::setPowerPools,
        P4kShipBaseData::describe);
    P4kShipFuel fuel = ship.fuel();
    sink.put(
        "fuel_hydrogen",
        row.getFuelHydrogen(),
        fuel.hydrogenScu(),
        row::setFuelHydrogen,
        String::valueOf);
    sink.put(
        "fuel_quantum",
        row.getFuelQuantum(),
        fuel.quantumScu(),
        row::setFuelQuantum,
        String::valueOf);
    insuranceFacts(row, ship.insurance(), sink);
  }

  /**
   * Hands the cargo columns to a sink. The cargo and the freight are the complete freight; an
   * incomplete freight leaves a confirmed one confirmed.
   *
   * @param row the ship
   * @param ship the record
   * @param sink takes one column
   */
  private static void cargoFacts(
      @NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull Sink sink) {
    P4kSourced<BigDecimal> freight = freight(ship);
    sink.put(SCU, row.getScu(), freight, row::setScu, BigDecimal::toPlainString);
    sink.put(
        "freight_scu", row.getFreightScu(), freight, row::setFreightScu, BigDecimal::toPlainString);
    boolean confirmed = Boolean.TRUE.equals(row.getFreightComplete());
    sink.put(
        "freight_complete",
        row.getFreightComplete(),
        P4kSourced.of(freightComplete(ship, confirmed), freight.origin()),
        row::setFreightComplete,
        String::valueOf);
    P4kShipCargo cargo = ship.cargo();
    putScu(
        sink, "installed_scu", row.getInstalledScu(), cargo.installedScu(), row::setInstalledScu);
    putScu(sink, "crafting_scu", row.getCraftingScu(), cargo.craftingScu(), row::setCraftingScu);
    putScu(sink, "mining_scu", row.getMiningScu(), cargo.miningScu(), row::setMiningScu);
  }

  /**
   * Tells what a record says about the confirmation of the freight.
   *
   * @param ship the record
   * @param confirmed whether the row holds a confirmed freight
   * @return {@code true} for a record that states the freight, {@code false} for one that leaves it
   *     open on a row without a confirmed one, else {@code null} to keep the stored state
   */
  @Nullable
  private static Boolean freightComplete(@NotNull P4kShipDto ship, boolean confirmed) {
    if (freight(ship).value() != null) {
      return true;
    }
    return (confirmed || ship.cargo().freightComplete() == null) ? null : Boolean.FALSE;
  }

  private static void putScu(
      @NotNull Sink sink,
      @NotNull String column,
      @Nullable BigDecimal current,
      @NotNull P4kSourced<Double> scu,
      @NotNull Consumer<BigDecimal> setter) {
    sink.put(column, current, inCargoScale(scu), setter, BigDecimal::toPlainString);
  }

  /**
   * Reads a record's power pools.
   *
   * @param ship the record
   * @return the pools, absent when the catalogue lists none or one of their values cannot be read
   */
  @NotNull
  private static P4kSourced<ShipPowerPools> powerPools(@NotNull P4kShipDto ship) {
    P4kComponentValue<ShipPowerPools> pools = ship.powerPools();
    return pools == null || !pools.unreadable().isEmpty()
        ? P4kSourced.absent()
        : P4kSourced.of(pools.value(), pools.origin());
  }

  /**
   * Renders power pools for the change report.
   *
   * @param pools the pools
   * @return the distribution, then each pool with its slot, kind, item type, size and most items
   */
  @NotNull
  private static String describe(@NotNull ShipPowerPools pools) {
    return pools.pools().stream()
        .map(pool ->
            "%d %s %s %s/%s"
                .formatted(
                    pool.slot(),
                    pool.kind(),
                    pool.itemType(),
                    stated(pool.poolSize()),
                    stated(pool.maxItemCount())))
        .collect(
            Collectors.joining(", ", "max " + stated(pools.maxDefaultDistribution()) + ": ", ""));
  }

  @NotNull
  private static String stated(@Nullable Object value) {
    return value == null ? "-" : value.toString();
  }

  /**
   * Hands the insurance fact columns to a sink.
   *
   * @param row the ship
   * @param insurance the record's insurance
   * @param sink takes one column
   */
  private static void insuranceFacts(
      @NotNull ShipType row, @NotNull P4kShipInsurance insurance, @NotNull Sink sink) {
    sink.put(
        "insurance_restore_on_claim",
        row.getInsuranceRestoreOnClaim(),
        insurance.restoreOnClaim(),
        row::setInsuranceRestoreOnClaim,
        String::valueOf);
    sink.put(
        "insurance_ship_class_name",
        row.getInsuranceShipClassName(),
        insurance.shipEntityClassName(),
        row::setInsuranceShipClassName,
        Function.identity());
    sink.put(
        "insurance_claim_minutes",
        row.getInsuranceClaimMinutes(),
        insurance.baseWaitTimeMinutes(),
        row::setInsuranceClaimMinutes,
        String::valueOf);
    sink.put(
        "insurance_mandatory_claim_minutes",
        row.getInsuranceMandatoryClaimMinutes(),
        insurance.mandatoryWaitTimeMinutes(),
        row::setInsuranceMandatoryClaimMinutes,
        String::valueOf);
    sink.put(
        "insurance_expedite_fee",
        row.getInsuranceExpediteFee(),
        insurance.expediteFee(),
        row::setInsuranceExpediteFee,
        String::valueOf);
  }

  /**
   * Renames a matched ship to its catalogue name unless another ship type holds that name, which is
   * reported instead ({@code name} is unique).
   *
   * @param row the matched ship
   * @param ship the record
   * @param writer the row's writer
   * @param context the run
   */
  private void leadName(
      @NotNull ShipType row,
      @NotNull P4kShipDto ship,
      @NotNull P4kRowWriter writer,
      @NotNull P4kImportContext context) {
    String target = storedName(ship);
    String current = context.key(P4kKind.SHIP, row, P4kRowKey.NAME, ShipType::getName);
    if (target == null || target.equals(current)) {
      return;
    }
    boolean held = context.shipRows().byName(target).stream().anyMatch(other -> !other.equals(row));
    if (held) {
      disagreement(row, ship, context, P4kFields.disagreement("name", current, target));
      return;
    }
    context.getReleasedNames().take(P4kKind.SHIP, target, shipTypeRepository::flush);
    writer.leadKey(P4kRowKey.NAME, "name", row, ShipType::getName, target, row::setName);
  }

  /**
   * Reports a stored cargo the row keeps because the catalogue leaves the freight open, when it
   * differs from the installed total.
   *
   * @param row the matched ship
   * @param ship the record
   * @param context the run
   */
  private void reportKeptCargo(
      @NotNull ShipType row, @NotNull P4kShipDto ship, @NotNull P4kImportContext context) {
    BigDecimal stored = row.getScu();
    BigDecimal installed = inCargoScale(ship.cargo().installedScu()).value();
    if (stored == null
        || installed == null
        || freight(ship).value() != null
        || !Boolean.FALSE.equals(ship.cargo().freightComplete())
        || P4kFields.sameValue(stored, installed)) {
      return;
    }
    disagreement(
        row,
        ship,
        context,
        P4kFields.disagreement(SCU, stored.toPlainString(), installed.toPlainString())
            + ";freightComplete=false");
  }

  /**
   * Records a disagreement of an APPLY in {@code external_sync_report}; a preview records none.
   *
   * @param row the ship
   * @param ship the record
   * @param context the run
   * @param detail the {@code column=…;stored=…;source=…} entry
   */
  private void disagreement(
      @NotNull ShipType row,
      @NotNull P4kShipDto ship,
      @NotNull P4kImportContext context,
      @NotNull String detail) {
    UUID runId = context.getRunId();
    if (context.isApply() && runId != null) {
      syncReportService.logP4kEvent(
          runId,
          SyncEventType.P4K_DISAGREEMENT,
          AGGREGATE,
          ship.parsedGuid(),
          row.getName(),
          detail);
    }
  }

  /**
   * Returns a record's complete freight in the scale of the cargo columns.
   *
   * @param ship the record
   * @return the freight in SCU, unreadable when it is negative or the columns cannot hold it
   */
  @NotNull
  private static P4kSourced<BigDecimal> freight(@NotNull P4kShipDto ship) {
    return inCargoScale(ship.cargoScu());
  }

  /**
   * Converts an amount to the scale of the cargo columns.
   *
   * @param scu the amount in SCU
   * @return the scaled amount, unreadable when it is negative or the columns cannot hold it
   */
  @NotNull
  private static P4kSourced<BigDecimal> inCargoScale(@NotNull P4kSourced<Double> scu) {
    return scu.map(amount -> {
      BigDecimal scaled = BigDecimal.valueOf(amount).setScale(SCU_SCALE, RoundingMode.HALF_UP);
      return scaled.signum() < 0 || scaled.precision() > SCU_PRECISION ? null : scaled;
    });
  }

  /**
   * Returns the name a record gives its ship type.
   *
   * @param ship the record
   * @return the stripped English name, or {@code null} when absent or blank
   */
  @Nullable
  private static String storedName(@NotNull P4kShipDto ship) {
    String name = StringNormalization.blankToNull(ship.nameEn());
    return name == null ? null : name.strip();
  }

  /**
   * Returns the English text of a localised label.
   *
   * @param text the label, or {@code null}
   * @return the trimmed English text; without one, {@link P4kGap#UNREADABLE} for a label the
   *     catalogue names but cannot give
   */
  @NotNull
  private static P4kSourced<String> text(@Nullable P4kLocalisedText text) {
    if (P4kLocalisedText.isUnreadable(text)) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    String en = StringNormalization.blankToNull(P4kLocalisedText.enOf(text));
    return P4kSourced.of(en == null ? null : en.strip(), P4kLocalisedText.originOf(text));
  }

  /**
   * Sets a value when present; the sink of a ship the run creates.
   *
   * @param column the column, unused
   * @param current the row's value, unused
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label unused
   * @param <V> the value type
   */
  private static <V> void setPresent(
      @NotNull String column,
      @Nullable V current,
      @NotNull P4kSourced<V> incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    V value = incoming.value();
    if (value != null) {
      setter.accept(value);
    }
  }
}
