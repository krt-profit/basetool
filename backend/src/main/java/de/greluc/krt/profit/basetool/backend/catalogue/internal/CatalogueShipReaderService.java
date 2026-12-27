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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every ship type, with its variant group and its paints, and every stored
 * default loadout for the exchange catalogue snapshots (REQ-CATX-024, REQ-CATX-025); game texts
 * other than the display name, UEX-only columns and the insurance and fuel facts stay behind.
 */
@Service
@RequiredArgsConstructor
class CatalogueShipReaderService implements CatalogueShipReader {

  /** Orders paints by their item's GUID text, an item without GUID last, then by item id text. */
  private static final Comparator<CatalogueShipFacts.Paint> PAINT_ORDER =
      Comparator.comparing(
              CatalogueShipFacts.Paint::itemP4kUuid,
              Comparator.nullsLast(Comparator.comparing(UUID::toString)))
          .thenComparing(paint -> paint.itemId().toString());

  private final CatalogueShipFactsRepository ships;
  private final ShipTypeP4kVariantRepository variants;
  private final ShipTypeLoadoutPortRepository ports;
  private final LoadoutItemRepository loadoutItems;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueShipFacts> allShips() {
    List<ShipType> rows = ships.findAllWithManufacturer();
    Map<UUID, UUID> idByGuid = new HashMap<>();
    rows.stream()
        .filter(row -> row.getP4kUuid() != null)
        .forEach(row -> idByGuid.put(row.getP4kUuid(), row.getId()));
    Map<UUID, ShipTypeP4kVariant> variantByGuid = new HashMap<>();
    variants.findAll().forEach(variant -> variantByGuid.put(variant.getVariantUuid(), variant));
    Map<UUID, List<CatalogueShipFacts.Paint>> paints = paintsByShip();
    return rows.stream()
        .map(row -> {
          UUID guid = row.getP4kUuid();
          ShipTypeP4kVariant variant = guid == null ? null : variantByGuid.get(guid);
          return facts(row, variant, idByGuid, paints.getOrDefault(row.getId(), List.of()));
        })
        .toList();
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, List<CatalogueLoadoutPortFacts>> defaultLoadouts() {
    List<ShipTypeLoadoutPort> all = ports.findAll();
    return CatalogueLoadoutPorts.byOwner(
        all,
        ShipTypeLoadoutPort::getShipTypeId,
        LoadoutPortForest::ofShip,
        loadoutItems.factoryPartTypes(all));
  }

  /**
   * Builds one ship type's facts.
   *
   * @param row the ship type
   * @param variant its variant row, or {@code null} when it is no variant
   * @param idByGuid every ship type's id by P4K GUID
   * @param paints its paints, ordered
   * @return the facts
   */
  @NotNull
  private static CatalogueShipFacts facts(
      @NotNull ShipType row,
      @Nullable ShipTypeP4kVariant variant,
      @NotNull Map<UUID, UUID> idByGuid,
      @NotNull List<CatalogueShipFacts.Paint> paints) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    Manufacturer manufacturer = row.getManufacturer();
    ShipVehicleKind kind = row.getVehicleKind();
    UUID baseGuid = variant == null ? null : variant.getBaseUuid();
    return new CatalogueShipFacts(
        row.getId(),
        row.getP4kUuid(),
        row.getName(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, row.getClassName()),
        new CatalogueAttested<>(
            manufacturer == null ? null : manufacturer.getId(),
            orEncrypted(origins.originOf("manufacturer_id", manufacturer))),
        manufacturer == null ? null : manufacturer.getP4kUuid(),
        new CatalogueAttested<>(
            kind == null ? null : kind.name(),
            CatalogueAttested.of(origins, "vehicle_kind", kind).origin()),
        new CatalogueAttested<>(
            baseGuid,
            variant == null ? P4kValueOrigin.ENCRYPTED : orEncrypted(variant.getP4kValueOrigin())),
        baseGuid == null ? null : idByGuid.get(baseGuid),
        CatalogueAttested.of(origins, "size_class", row.getSizeClass()),
        CatalogueAttested.of(origins, "crew_max", row.getCrewMax()),
        CatalogueAttested.of(origins, "mass", row.getMass()),
        CatalogueAttested.of(origins, "health", row.getHealth()),
        CatalogueAttested.of(origins, "scu", row.cargoCapacityScu()),
        CatalogueAttested.of(origins, "installed_scu", row.getInstalledScu()),
        CatalogueAttested.of(origins, "crafting_scu", row.getCraftingScu()),
        CatalogueAttested.of(origins, "mining_scu", row.getMiningScu()),
        CatalogueAttested.of(origins, "cargo_container_scu", row.getCargoContainerScu()),
        CatalogueAttested.of(origins, "item_port_tags", row.getItemPortTags()),
        CatalogueAttested.of(origins, "required_item_tags", row.getRequiredItemTags()),
        paints,
        !row.isHidden(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt(),
        row.getScwikiSyncedAt() != null,
        row.getScwikiDeletedAt(),
        row.getUexDeletedAt());
  }

  /**
   * Reads every paint link, grouped by ship type.
   *
   * @return the paints ordered by item GUID, by ship type id
   */
  @NotNull
  private Map<UUID, List<CatalogueShipFacts.Paint>> paintsByShip() {
    Map<UUID, List<CatalogueShipFacts.Paint>> byShip = new HashMap<>();
    for (StoredShipPaint paint : ships.findAllPaints()) {
      byShip
          .computeIfAbsent(paint.shipTypeId(), _ -> new ArrayList<>())
          .add(
              new CatalogueShipFacts.Paint(
                  paint.gameItemId(), paint.itemP4kUuid(), orEncrypted(paint.p4kValueOrigin())));
    }
    byShip.replaceAll((_, owned) -> owned.stream().sorted(PAINT_ORDER).toList());
    return byShip;
  }

  /**
   * Reads a stored origin fail-closed.
   *
   * @param origin the stored origin
   * @return the origin, {@link P4kValueOrigin#ENCRYPTED} for {@code null}
   */
  @NotNull
  private static P4kValueOrigin orEncrypted(@Nullable P4kValueOrigin origin) {
    return origin == null ? P4kValueOrigin.ENCRYPTED : origin;
  }
}
