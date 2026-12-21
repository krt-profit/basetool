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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceGroupFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceTypeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCargoContainerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code commodities} (REQ-CATX-019): the member variant carries
 * every row with every value, its whole resource group path and its resource type, the public
 * variant each value only when the unencrypted game data attests it, the group path as far as each
 * link is attested, and only rows an admin did not hide with at least one such value; each variant
 * marks the corrected values it delivers of the commodity's record and of its groups' records
 * (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogCommodityRows implements ExchangeCatalogRowSource {

  /** Orders the commodities by their id's text. */
  private static final Comparator<CatalogueCommodityFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueCommodityReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.COMMODITIES;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.MATERIAL);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueCommodityFacts> sorted = new ArrayList<>(reader.allCommodities());
    sorted.sort(BY_ID_TEXT);
    Records records =
        new Records(
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.COMMODITY),
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.RESOURCE_GROUP),
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.RESOURCE_TYPE));
    return switch (variant) {
      case MEMBER -> sorted.stream().map(row -> memberRow(row, records)).toList();
      case PUBLIC ->
          sorted.stream().map(row -> publicRow(row, records)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a commodity to its member row, every value and its whole group path whatever its origin.
   *
   * @param commodity the commodity
   * @param records the corrections of the commodity, resource group and resource type records
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogCommodityDto memberRow(
      @NotNull CatalogueCommodityFacts commodity, @NotNull Records records) {
    ExchangeCatalogRowState state = stateOf(commodity);
    ExchangeCatalogRetiredDto retired = state.retired();
    List<CatalogueResourceGroupFacts> groups = commodity.resourceGroups();
    CatalogueResourceTypeFacts type = commodity.resourceType();
    return new ExchangeCatalogCommodityDto(
        commodity.id(),
        commodity.p4kUuid(),
        retired,
        commodity.shown() && retired == null,
        state.sources(),
        commodity.name(),
        commodity.type().value(),
        commodity.density().value(),
        commodity.resourceTypeGuid().value(),
        commodity.refinedCommodityId().value(),
        commodity.refinedCommodityP4kUuid(),
        groups.stream().map(group -> group(group, false)).toList(),
        type == null ? null : resourceType(type, false),
        records.markers(commodity, groups, type, false, ExchangeCatalogCorrections::member));
  }

  /**
   * Maps a commodity to its public row: none for a row an admin or a review hid or a source other
   * than the P4K deletion retired, or for a row without a single unencrypted value. The correction
   * markers never make a row public.
   *
   * @param commodity the commodity
   * @param records the corrections of the commodity, resource group and resource type records
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogCommodityPublicDto> publicRow(
      @NotNull CatalogueCommodityFacts commodity, @NotNull Records records) {
    ExchangeCatalogRowState state = stateOf(commodity);
    if (!commodity.shown() || state.withheldFromPublic()) {
      return Optional.empty();
    }
    boolean anyPublic =
        Stream.of(
                commodity.type(),
                commodity.density(),
                commodity.resourceTypeGuid(),
                commodity.refinedCommodityId(),
                commodity.resourceGroupId())
            .anyMatch(CatalogueAttested::unencrypted);
    if (!anyPublic) {
      return Optional.empty();
    }
    List<CatalogueResourceGroupFacts> groups = publicGroups(commodity);
    boolean refinedPublic = commodity.refinedCommodityId().unencrypted();
    CatalogueResourceTypeFacts type = publicType(commodity);
    return Optional.of(
        new ExchangeCatalogCommodityPublicDto(
            commodity.id(),
            commodity.p4kUuid(),
            state.retired(),
            commodity.type().unencryptedValue(),
            commodity.density().unencryptedValue(),
            commodity.resourceTypeGuid().unencryptedValue(),
            commodity.refinedCommodityId().unencryptedValue(),
            refinedPublic ? commodity.refinedCommodityP4kUuid() : null,
            groups.stream().map(group -> group(group, true)).toList(),
            type == null ? null : resourceType(type, true),
            records.markers(commodity, groups, type, true, ExchangeCatalogCorrections::publicOf)));
  }

  /**
   * Cuts a commodity's group path before the first link the unencrypted game data does not attest:
   * no group without an attested group link of the commodity, and a group only while its own parent
   * link, an absent parent included, is attested.
   *
   * @param commodity the commodity
   * @return the public part of the path
   */
  @NotNull
  private static List<CatalogueResourceGroupFacts> publicGroups(
      @NotNull CatalogueCommodityFacts commodity) {
    if (!commodity.resourceGroupId().unencrypted()) {
      return List.of();
    }
    List<CatalogueResourceGroupFacts> all = commodity.resourceGroups();
    int end = 0;
    while (end < all.size() && all.get(end).parentOrigin() == P4kValueOrigin.UNENCRYPTED) {
      end++;
    }
    return all.subList(0, end);
  }

  /**
   * Returns the resource type the public variant delivers: the one of an attested type link that no
   * review hid.
   *
   * @param commodity the commodity
   * @return the resource type, or {@code null} when the public variant delivers none
   */
  @Nullable
  private static CatalogueResourceTypeFacts publicType(@NotNull CatalogueCommodityFacts commodity) {
    CatalogueResourceTypeFacts type = commodity.resourceType();
    return type != null && type.p4kHiddenAt() == null && commodity.resourceTypeGuid().unencrypted()
        ? type
        : null;
  }

  /**
   * Maps a resource type.
   *
   * @param type the resource type
   * @param publicOnly whether each value and container needs an unencrypted attestation
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogResourceTypeDto resourceType(
      @NotNull CatalogueResourceTypeFacts type, boolean publicOnly) {
    return new ExchangeCatalogResourceTypeDto(
        type.id(),
        type.p4kUuid(),
        publicOnly ? type.className().unencryptedValue() : type.className().value(),
        publicOnly
            ? type.validateDefaultCargoBox().unencryptedValue()
            : type.validateDefaultCargoBox().value(),
        containers(type, publicOnly).stream()
            .map(index -> {
              CatalogueResourceTypeFacts.CargoContainer container =
                  type.cargoContainers().get(index);
              return new ExchangeCatalogCargoContainerDto(
                  container.slot(), container.entityClassGuid());
            })
            .toList());
  }

  /**
   * Lists the indices of the cargo containers a variant delivers.
   *
   * @param type the resource type
   * @param publicOnly whether a container needs an unencrypted attestation
   * @return the delivered indices, in the catalogue's order
   */
  @NotNull
  static List<Integer> containers(@NotNull CatalogueResourceTypeFacts type, boolean publicOnly) {
    return IntStream.range(0, type.cargoContainers().size())
        .filter(index ->
            !publicOnly || type.cargoContainers().get(index).origin() == P4kValueOrigin.UNENCRYPTED)
        .boxed()
        .toList();
  }

  /**
   * Maps a resource group.
   *
   * @param group the group
   * @param publicOnly whether the group's record name needs an unencrypted attestation
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogResourceGroupDto group(
      @NotNull CatalogueResourceGroupFacts group, boolean publicOnly) {
    return new ExchangeCatalogResourceGroupDto(
        group.id(),
        group.p4kUuid(),
        publicOnly ? group.className().unencryptedValue() : group.className().value());
  }

  /**
   * Derives a commodity's source state; the UEX deletion of a commodity is not tracked.
   *
   * @param commodity the commodity
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueCommodityFacts commodity) {
    return new ExchangeCatalogRowState(
        commodity.p4kUuid() != null,
        commodity.p4kHiddenAt(),
        commodity.p4kDeletedAt(),
        commodity.scwikiKnown(),
        commodity.scwikiDeletedAt(),
        null);
  }

  /**
   * The corrections of the records a commodity row draws from.
   *
   * @param commodities the commodity records' corrections by GUID
   * @param groups the resource group records' corrections by GUID
   * @param types the resource type records' corrections by GUID
   */
  private record Records(
      @NotNull Map<UUID, List<CatalogueCorrection>> commodities,
      @NotNull Map<UUID, List<CatalogueCorrection>> groups,
      @NotNull Map<UUID, List<CatalogueCorrection>> types) {

    /**
     * Builds a row's markers: those of the commodity's own record first, then those of each
     * delivered group in path order, then those of the delivered resource type.
     *
     * @param commodity the commodity
     * @param delivered the resource groups the row delivers, in path order
     * @param type the resource type the row delivers, or {@code null}
     * @param publicOnly whether the row is of the public variant
     * @param markers builds one record's markers of the variant
     * @param <T> the marker's type
     * @return the markers
     */
    @NotNull
    <T> List<T> markers(
        @NotNull CatalogueCommodityFacts commodity,
        @NotNull List<CatalogueResourceGroupFacts> delivered,
        @Nullable CatalogueResourceTypeFacts type,
        boolean publicOnly,
        @NotNull
            BiFunction<List<CatalogueCorrection>, ExchangeCatalogCorrections.Placement, List<T>>
                markers) {
      List<T> all =
          new ArrayList<>(
              markers.apply(
                  ExchangeCatalogCorrections.of(
                      commodities, commodity.p4kUuid(), commodity.p4kDeletedAt()),
                  new ExchangeCatalogCommodityCorrectionPlacement(
                      commodity, publicOnly, delivered.size())));
      for (int i = 0; i < delivered.size(); i++) {
        CatalogueResourceGroupFacts group = delivered.get(i);
        boolean classNameDelivered = !publicOnly || group.className().unencrypted();
        all.addAll(
            markers.apply(
                ExchangeCatalogCorrections.of(groups, group.p4kUuid(), null),
                new ExchangeCatalogResourceGroupPlacement(
                    i, classNameDelivered, delivered.size())));
      }
      if (type != null) {
        all.addAll(
            markers.apply(
                ExchangeCatalogCorrections.of(types, type.p4kUuid(), type.p4kDeletedAt()),
                new ExchangeCatalogResourceTypePlacement(
                    type, containers(type, publicOnly), publicOnly)));
      }
      return all;
    }
  }
}
