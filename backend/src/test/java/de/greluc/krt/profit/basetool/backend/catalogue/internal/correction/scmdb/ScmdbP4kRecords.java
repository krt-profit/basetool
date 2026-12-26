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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingReferences;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameplayPropertyDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Builds the synthetic parsed P4K records the scmdb mapping tests read. */
final class ScmdbP4kRecords {

  /** Non-instantiable holder of builders. */
  private ScmdbP4kRecords() {}

  /**
   * Builds a catalogue holding only what the scmdb mapping reads.
   *
   * @param manufacturers the manufacturers
   * @param items the items
   * @param blueprints the blueprints
   * @param properties the gameplay properties
   * @return the catalogue
   */
  @NotNull
  static P4kCatalogue catalogue(
      @NotNull List<P4kManufacturerDto> manufacturers,
      @NotNull List<P4kItemDto> items,
      @NotNull List<P4kBlueprintDto> blueprints,
      @NotNull List<P4kGameplayPropertyDto> properties) {
    return new P4kCatalogue(
        new P4kCatalogueHead(null, null, Map.of(), true),
        manufacturers,
        items,
        List.of(),
        List.of(),
        blueprints,
        List.of(),
        List.of(),
        List.of(),
        P4kShipStorePledges.ABSENT,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        P4kCraftingReferences.of(properties, List.of(), null),
        P4kReputationCatalogue.EMPTY,
        P4kContractCatalogue.EMPTY,
        P4kGameTexts.EMPTY);
  }

  /**
   * Builds a manufacturer whose class name is its code and whose name key no other record shares.
   *
   * @param guid the GUID
   * @param nameEn the English name
   * @param code the manufacturer code
   * @return the manufacturer
   */
  @NotNull
  static P4kManufacturerDto manufacturer(
      @NotNull String guid, @NotNull String nameEn, @NotNull String code) {
    return manufacturer(
        guid, code, code, "@manufacturer_" + code, nameEn, "entities/scitem/manufacturers/" + code);
  }

  /**
   * Builds a manufacturer record.
   *
   * @param guid the GUID
   * @param className the class name
   * @param code the manufacturer code
   * @param nameKey the localisation key of the name, e.g. {@code @manufacturer_NameLNDR}
   * @param nameEn the English name
   * @param recordPath the record path
   * @return the manufacturer
   */
  @NotNull
  static P4kManufacturerDto manufacturer(
      @NotNull String guid,
      @NotNull String className,
      @NotNull String code,
      @NotNull String nameKey,
      @NotNull String nameEn,
      @NotNull String recordPath) {
    return new P4kManufacturerDto(
        guid,
        className,
        recordPath,
        P4kValueOrigin.UNENCRYPTED,
        new P4kLocalisedText(nameKey, nameEn, null, P4kValueOrigin.UNENCRYPTED),
        null,
        sourced(code));
  }

  /**
   * Builds an item with an attach type and a manufacturer.
   *
   * @param guid the GUID
   * @param type the attach type
   * @param manufacturerGuid the manufacturer's GUID
   * @return the item
   */
  @NotNull
  static P4kItemDto item(
      @NotNull String guid, @NotNull String type, @NotNull String manufacturerGuid) {
    return new P4kItemDto(
        guid,
        "SYNTHETIC_ITEM",
        "entities/scitem/synthetic_item",
        P4kValueOrigin.UNENCRYPTED,
        new P4kLocalisedText("@item_synthetic", "Synthetic Item", null, P4kValueOrigin.UNENCRYPTED),
        null,
        sourced(type),
        sourced("UNDEFINED"),
        sourced(1),
        sourced(1),
        sourced("Civilian"),
        sourced(12.5),
        sourced(manufacturerGuid),
        sourced("player"),
        null,
        null,
        null,
        P4kSourced.missing(P4kGap.UNKNOWN),
        null,
        null,
        null,
        P4kItemLoadoutValues.NONE);
  }

  /**
   * Builds a blueprint.
   *
   * @param guid the GUID
   * @param nameEn the English name
   * @param producedItemGuid the produced item's GUID
   * @param tiers the tiers, or {@code null}
   * @return the blueprint
   */
  @NotNull
  static P4kBlueprintDto blueprint(
      @NotNull String guid,
      @NotNull String nameEn,
      @NotNull String producedItemGuid,
      @Nullable List<P4kBlueprintDto.Tier> tiers) {
    return new P4kBlueprintDto(
        guid,
        "BP_SYNTHETIC",
        "crafting/blueprints/bp_synthetic",
        P4kValueOrigin.UNENCRYPTED,
        "BP_SYNTHETIC",
        new P4kLocalisedText("@bp_synthetic", nameEn, null, P4kValueOrigin.UNENCRYPTED),
        P4kSourced.absent(),
        sourced(producedItemGuid),
        sourced(60),
        P4kSourced.absent(),
        tiers,
        sourced(true),
        P4kSourced.absent());
  }

  /**
   * Builds a tier.
   *
   * @param mandatory the mandatory cost, or {@code null}
   * @param optional the optional costs, or {@code null}
   * @return the tier
   */
  @NotNull
  static P4kBlueprintDto.Tier tier(
      @Nullable P4kBlueprintDto.CostLine mandatory,
      @Nullable List<P4kBlueprintDto.CostLine> optional) {
    return new P4kBlueprintDto.Tier(
        sourced(60), mandatory, optional, P4kValueOrigin.UNENCRYPTED, Set.of());
  }

  /**
   * Builds a selection cost line.
   *
   * @param slot the selection's debug name, or {@code null}
   * @param options the options, {@code null} for one the export does not give
   * @return the line
   */
  @NotNull
  static P4kBlueprintDto.CostLine select(
      @Nullable String slot, P4kBlueprintDto.CostLine... options) {
    return new P4kBlueprintDto.CostLine(
        "select",
        1,
        slot,
        Arrays.asList(options),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        Set.of());
  }

  /**
   * Builds a resource cost line with modifiers.
   *
   * @param slot the line's debug name, or {@code null}
   * @param modifiers the modifiers, {@code null} for one the export cannot read
   * @return the line
   */
  @NotNull
  static P4kBlueprintDto.CostLine line(
      @Nullable String slot, P4kBlueprintDto.Modifier... modifiers) {
    return new P4kBlueprintDto.CostLine(
        "resource",
        null,
        slot,
        null,
        null,
        null,
        0.5,
        null,
        0,
        null,
        Arrays.asList(modifiers),
        null,
        Set.of());
  }

  /**
   * Builds a modifier.
   *
   * @param propertyGuid the gameplay property's GUID
   * @param ranges the ranges
   * @return the modifier
   */
  @NotNull
  static P4kBlueprintDto.Modifier modifier(
      @NotNull String propertyGuid, P4kBlueprintDto.Range... ranges) {
    return new P4kBlueprintDto.Modifier(propertyGuid, List.of(ranges), Set.of());
  }

  /**
   * Builds a multiplier range over the full quality span.
   *
   * @param atStart the value at the start quality
   * @param atEnd the value at the end quality
   * @return the range
   */
  @NotNull
  static P4kBlueprintDto.Range range(double atStart, double atEnd) {
    return new P4kBlueprintDto.Range("multiplier", 0.0, 1000.0, atStart, atEnd, Set.of());
  }

  /**
   * Builds a gameplay property.
   *
   * @param guid the GUID
   * @param className the class name
   * @return the property
   */
  @NotNull
  static P4kGameplayPropertyDto property(@NotNull String guid, @NotNull String className) {
    return new P4kGameplayPropertyDto(guid, className, null);
  }

  /**
   * Wraps a value as an unencrypted catalogue value.
   *
   * @param value the value
   * @param <T> the value type
   * @return the sourced value
   */
  @NotNull
  private static <T> P4kSourced<T> sourced(@NotNull T value) {
    return new P4kSourced<>(value, P4kValueOrigin.UNENCRYPTED);
  }
}
