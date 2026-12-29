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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemMountFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemStatValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of a P4K item record in one variant of its row (REQ-CATX-015): a column, a
 * stat base value read one to one from the corrected field, a default mount of a named vehicle, an
 * entry of the tag lists or a field of a declared port. Any other path, a game text among them, is
 * not placed.
 *
 * @param item the item
 * @param publicOnly whether a column is delivered only when attested as unencrypted
 * @param stats the stat values the variant delivers, in row order
 * @param mounts the default mounts the variant delivers, in row order
 * @param tags whether the variant delivers the tag lists
 * @param ports where the variant delivers the declared ports
 */
record ExchangeCatalogItemCorrectionPlacement(
    @NotNull CatalogueItemFacts item,
    boolean publicOnly,
    @NotNull @Unmodifiable List<CatalogueItemStatValue> stats,
    @NotNull @Unmodifiable List<CatalogueItemMountFacts> mounts,
    boolean tags,
    @NotNull ExchangeCatalogItemPortPlacement ports)
    implements ExchangeCatalogCorrections.Placement {

  /** The p4kx paths of the item columns, each delivered under the same name. */
  private static final Map<String, Function<CatalogueItemFacts, CatalogueAttested<?>>> COLUMNS =
      Map.of(
          "className", CatalogueItemFacts::className,
          "type", CatalogueItemFacts::type,
          "subType", CatalogueItemFacts::subType,
          "size", CatalogueItemFacts::size,
          "grade", CatalogueItemFacts::grade,
          "itemClass", CatalogueItemFacts::itemClass,
          "mass", CatalogueItemFacts::mass,
          "manufacturerGuid", CatalogueItemFacts::manufacturerId);

  /** The p4kx paths a stat base value is read from without a computation over other fields. */
  private static final Map<String, BlueprintStatProperty> STATS =
      Map.ofEntries(
          Map.entry("stats.health", BlueprintStatProperty.HEALTH_MAX_HEALTH),
          Map.entry("stats.shield.maxHealth", BlueprintStatProperty.SHIELD_MAX_HEALTH),
          Map.entry("stats.powerPlant.powerOutput", BlueprintStatProperty.POWER_GENERATION),
          Map.entry("stats.cooler.coolingRate", BlueprintStatProperty.COOLANT_GENERATION),
          Map.entry("stats.quantumDrive.driveSpeed", BlueprintStatProperty.QUANTUM_SPEED),
          Map.entry(
              "stats.quantumDrive.fuelRequirement", BlueprintStatProperty.QUANTUM_FUEL_REQUIREMENT),
          Map.entry(
              "stats.radar.aimAssistDistanceMin",
              BlueprintStatProperty.RADAR_MIN_AIM_ASSIST_DISTANCE),
          Map.entry(
              "stats.radar.aimAssistDistanceMax",
              BlueprintStatProperty.RADAR_MAX_AIM_ASSIST_DISTANCE),
          Map.entry("stats.tractorBeam.maxForce", BlueprintStatProperty.TRACTOR_FORCE),
          Map.entry("stats.tractorBeam.maxDistance", BlueprintStatProperty.TRACTOR_MAX_DISTANCE),
          Map.entry(
              "stats.tractorBeam.fullStrengthDistance",
              BlueprintStatProperty.TRACTOR_FULL_STRENGTH_DISTANCE),
          Map.entry("stats.tractorBeam.maxVolume", BlueprintStatProperty.TRACTOR_MAX_VOLUME),
          Map.entry(
              "stats.weaponModifier.salvage.radiusMultiplier",
              BlueprintStatProperty.HULL_SCRAPING_RADIUS),
          Map.entry(
              "stats.weaponModifier.salvage.salvageSpeedMultiplier",
              BlueprintStatProperty.HULL_SCRAPING_SPEED),
          Map.entry(
              "stats.weaponModifier.salvage.extractionEfficiency",
              BlueprintStatProperty.HULL_SCRAPING_EFFICIENCY),
          Map.entry(
              "stats.clothing.temperatureResistanceMin",
              BlueprintStatProperty.ARMOR_TEMPERATURE_MIN),
          Map.entry(
              "stats.clothing.temperatureResistanceMax",
              BlueprintStatProperty.ARMOR_TEMPERATURE_MAX),
          Map.entry(
              "stats.clothing.radiationCapacity", BlueprintStatProperty.ARMOR_RADIATION_CAPACITY),
          Map.entry(
              "stats.clothing.radiationDissipationRate",
              BlueprintStatProperty.ARMOR_RADIATION_DISSIPATION));

  /** The p4kx paths of the tag lists, each corrected one entry at a time. */
  private static final Map<String, String> TAG_LISTS =
      Map.of("tags.tags", "/tags", "tags.requiredTags", "/requiredTags");

  /** A count of a default mount, its vehicle named by GUID: group 1 the GUID, group 2 the count. */
  private static final Pattern MOUNT =
      Pattern.compile(
          "defaultMounts\\.vehicles\\[vehicleGuid=([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
              + "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})]\\.(editable|fixed)");

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    String port = ports.pointer(correction);
    if (port != null) {
      return port;
    }
    String path = correction.placementPath();
    if (correction.index() != null) {
      return tags ? TAG_LISTS.get(path) : null;
    }
    Function<CatalogueItemFacts, CatalogueAttested<?>> column = COLUMNS.get(path);
    if (column != null) {
      return !publicOnly || column.apply(item).unencrypted() ? "/" + path : null;
    }
    BlueprintStatProperty property = STATS.get(path);
    if (property != null) {
      return statPointer(property);
    }
    Matcher mount = MOUNT.matcher(path);
    return mount.matches() ? mountPointer(UUID.fromString(mount.group(1)), mount.group(2)) : null;
  }

  /**
   * Points at the P4K value of a stat the variant delivers.
   *
   * @param property the stat
   * @return {@code /stats/<i>/value}, or {@code null} when the variant delivers no P4K value of it
   */
  @Nullable
  private String statPointer(@NotNull BlueprintStatProperty property) {
    for (int i = 0; i < stats.size(); i++) {
      CatalogueItemStatValue stat = stats.get(i);
      if (property.name().equals(stat.property())
          && GameItemStatSource.P4K.name().equals(stat.source())) {
        return "/stats/" + i + "/value";
      }
    }
    return null;
  }

  /**
   * Points at a count of a default mount the variant delivers.
   *
   * @param vehicleGuid the vehicle's GUID
   * @param count {@code editable} or {@code fixed}
   * @return {@code /defaultMounts/<i>/<count>}, or {@code null} when the variant delivers no mount
   *     of the vehicle
   */
  @Nullable
  private String mountPointer(@NotNull UUID vehicleGuid, @NotNull String count) {
    for (int i = 0; i < mounts.size(); i++) {
      if (vehicleGuid.equals(mounts.get(i).vehicleGuid())) {
        return "/defaultMounts/" + i + "/" + count;
      }
    }
    return null;
  }
}
