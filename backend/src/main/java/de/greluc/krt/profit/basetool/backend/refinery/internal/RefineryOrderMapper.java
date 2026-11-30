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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethodMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.CentralMapperConfig;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryGoodDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryYieldBonusDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

/** MapStruct mapper between Refinery Order entities and DTOs. */
@Mapper(
    config = CentralMapperConfig.class,
    uses = {
      UserMapper.class,
      MaterialMapper.class,
      SquadronMapper.class,
      LocationMapper.class,
      RefiningMethodMapper.class,
      RefineryOrderMissionLookup.class,
      RefineryOrderProvenanceLookup.class
    })
public interface RefineryOrderMapper {
  /**
   * Maps a {@link RefineryOrder} to its full DTO, deriving {@code profit} via {@link
   * #computeProfit}, publishing the owning org unit as {@code owningSquadron} and the provenance
   * with its clients named by {@link RefineryOrderProvenanceLookup}.
   *
   * @param entity the entity to project; {@code null} returns {@code null}
   * @return the refinery-order DTO
   */
  @Mapping(target = "profit", expression = "java(computeProfit(entity))")
  @Mapping(target = "mission", source = "missionId")
  @Mapping(target = "owningSquadron", source = "owningOrgUnit")
  @Mapping(target = "owningOrgUnitId", ignore = true)
  @Mapping(target = "provenance", source = "entity")
  RefineryOrderDto toDto(RefineryOrder entity);

  /**
   * Maps one good of an order. {@code yieldBonusPercent} is a UEX enrichment the entity does not
   * carry; {@link #toDto(RefineryOrder, Map)} fills it afterwards, so it is {@code null} here.
   *
   * @param good the good to project; {@code null} returns {@code null}.
   * @return the good's DTO without its yield bonus.
   */
  @Mapping(target = "yieldBonusPercent", ignore = true)
  RefineryGoodDto toDto(RefineryGood good);

  /**
   * Maps a refinery order like {@link #toDto(RefineryOrder)} and fills {@code yieldBonusPercent} on
   * each good whose input material is in the map; others stay {@code null}.
   *
   * @param entity the refinery order, may be {@code null}
   * @param yieldByMaterialId per-material yield bonus
   * @return the enriched DTO, or {@code null} when {@code entity} is {@code null}
   */
  default RefineryOrderDto toDto(
      RefineryOrder entity, Map<UUID, RefineryYieldBonusDto> yieldByMaterialId) {
    RefineryOrderDto base = toDto(entity);
    if (base == null
        || base.goods() == null
        || yieldByMaterialId == null
        || yieldByMaterialId.isEmpty()) {
      return base;
    }
    List<RefineryGoodDto> enriched =
        base.goods().stream().map(g -> applyYield(g, yieldByMaterialId)).toList();
    return new RefineryOrderDto(
        base.id(),
        base.owner(),
        base.location(),
        base.mission(),
        base.startedAt(),
        base.durationMinutes(),
        base.expenses(),
        base.otherExpenses(),
        base.oreSales(),
        base.profit(),
        base.refiningMethod(),
        base.status(),
        enriched,
        base.owningSquadron(),
        base.version(),
        base.owningOrgUnitId(),
        base.gameDataVersion(),
        base.financesVersion(),
        base.provenance());
  }

  /**
   * Maps a {@link RefineryOrder} to its slim list-row DTO, with the same profit computation and the
   * owning org unit as {@code owningSquadron}.
   *
   * @param entity the order to project
   * @param canEdit whether the caller may edit the order, resolved by the caller of the mapper
   * @return the list-row DTO
   */
  @Mapping(target = "profit", expression = "java(computeProfit(entity))")
  @Mapping(target = "mission", source = "entity.missionId")
  @Mapping(target = "owningSquadron", source = "entity.owningOrgUnit")
  @Mapping(target = "provenance", source = "entity")
  RefineryOrderListDto toListDto(RefineryOrder entity, boolean canEdit);

  /**
   * Builds a new {@link RefineryOrder} entity from a create request. Id, version, status, owner and
   * org unit are owned by the service and stay unset here; the goods are added by {@link
   * #addGoods}.
   *
   * @param request the create request; {@code null} returns {@code null}
   * @return a transient order with shallow id-only references
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "version", ignore = true)
  @Mapping(target = "status", ignore = true)
  @Mapping(target = "owner", ignore = true)
  @Mapping(target = "missionId", source = "mission.id")
  @Mapping(target = "owningOrgUnit", ignore = true)
  @Mapping(target = "storedAt", ignore = true)
  @Mapping(target = "readyNotifiedAt", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "gameDataVersion", ignore = true)
  @Mapping(target = "financesVersion", ignore = true)
  @Mapping(target = "provenance", ignore = true)
  @Mapping(target = "goods", ignore = true)
  RefineryOrder toEntity(RefineryOrderCreateRequest request);

  /**
   * Maps one inbound good. The back-reference to its order is wired by {@link
   * RefineryOrder#addGood}; version and timestamps belong to the persistence provider.
   *
   * @param dto the inbound good; {@code null} returns {@code null}.
   * @return a transient good without its order.
   */
  @Mapping(target = "refineryOrder", ignore = true)
  @Mapping(target = "version", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  RefineryGood toEntity(RefineryGoodDto dto);

  /**
   * Adds the create request's goods to the order {@link #toEntity(RefineryOrderCreateRequest)}
   * built, each through {@link RefineryOrder#addGood} so it carries its back-reference.
   *
   * @param request the create request
   * @param order the order built from it
   */
  @AfterMapping
  default void addGoods(RefineryOrderCreateRequest request, @MappingTarget RefineryOrder order) {
    if (request.goods() != null) {
      request.goods().forEach(good -> order.addGood(toEntity(good)));
    }
  }

  /**
   * Maps an update request to the {@link RefineryOrderUpdate} that {@code
   * RefineryOrderService#updateRefineryOrderParts} applies. The order is identified by the path, so
   * the request carries no id, owner or org unit.
   *
   * @param request the update request; {@code null} returns {@code null}
   * @return the requested values with shallow references and the echoed section counters
   */
  @Mapping(target = "missionId", source = "mission.id")
  @Mapping(
      target = "missionReferenceWithoutId",
      expression = "java(request.mission() != null && request.mission().id() == null)")
  RefineryOrderUpdate toUpdate(RefineryOrderUpdateRequest request);

  /**
   * Computes profit as {@code oreSales − expenses − otherExpenses}, treating {@code null} values as
   * 0.
   */
  default Double computeProfit(RefineryOrder entity) {
    if (entity == null) {
      return 0d;
    }
    double sales = entity.getOreSales() != null ? entity.getOreSales() : 0d;
    double costs = entity.getExpenses() != null ? entity.getExpenses() : 0d;
    double other = entity.getOtherExpenses() != null ? entity.getOtherExpenses() : 0d;
    return sales - costs - other;
  }

  /**
   * Returns a copy of {@code good} with {@code yieldBonusPercent} set from {@code
   * yieldByMaterialId} when a row for the input material exists; the original DTO when the lookup
   * misses or {@code inputMaterial} is null. Records are immutable, hence the copy.
   */
  private static RefineryGoodDto applyYield(
      RefineryGoodDto good, Map<UUID, RefineryYieldBonusDto> yieldByMaterialId) {
    if (good == null || good.inputMaterial() == null || good.inputMaterial().id() == null) {
      return good;
    }
    RefineryYieldBonusDto bonus = yieldByMaterialId.get(good.inputMaterial().id());
    if (bonus == null) {
      return good;
    }
    return new RefineryGoodDto(
        good.id(),
        good.inputMaterial(),
        good.inputQuantity(),
        good.outputMaterial(),
        good.outputQuantity(),
        good.quality(),
        bonus.percent());
  }
}
