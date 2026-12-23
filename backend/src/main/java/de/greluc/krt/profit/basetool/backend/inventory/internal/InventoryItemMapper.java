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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ManufacturerRefDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import de.greluc.krt.profit.basetool.backend.inventory.api.DonationAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.DonationEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockViewerAccess;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.CentralMapperConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;

/** MapStruct mapper between Inventory Item entities and DTOs. */
@Mapper(
    config = CentralMapperConfig.class,
    uses = {UserMapper.class, MaterialMapper.class, SquadronMapper.class})
public abstract class InventoryItemMapper {

  protected StockViewerAccess stockAccess;

  protected InventoryEarmarkLookup earmarkTargets;

  /**
   * Receives the stock-viewer access seam that decides {@code canEdit} from the container.
   *
   * @param access the container's {@link StockViewerAccess}
   */
  @Autowired
  void setStockAccess(StockViewerAccess access) {
    this.stockAccess = access;
  }

  /**
   * Receives the lookup that resolves each earmark's Auftrag, Mission or Spende from the container.
   *
   * @param lookup the container's {@link InventoryEarmarkLookup}
   */
  @Autowired
  void setEarmarkTargets(InventoryEarmarkLookup lookup) {
    this.earmarkTargets = lookup;
  }

  /**
   * Resolves the caller-dependent {@code canEdit} projection of one Lager row: the row's scope
   * gate, and then owner or Logistician-or-above.
   *
   * @param inventoryItem the row being mapped; {@code null} or id-less yields {@code false}.
   * @return whether the current caller may write to it.
   */
  protected boolean resolveCanEdit(InventoryItem inventoryItem) {
    return inventoryItem != null
        && inventoryItem.getId() != null
        && stockAccess.mayEditInventoryItem(
            inventoryItem.getId(),
            inventoryItem.getUser() == null ? null : inventoryItem.getUser().getId());
  }

  /**
   * Maps an {@link InventoryItem} entity to its outbound DTO, including the job-order and mission
   * allocations and their per-dimension remainders (REQ-INV-027).
   *
   * <p>The owning org unit (Staffel or Spezialkommando) is published as {@code owningSquadron}.
   * Exactly one of {@code material} and {@code gameItem} is populated (REQ-INV-029). The allocation
   * collections and their aggregates must be initialised before mapping.
   *
   * @param inventoryItem the entity to project; {@code null} returns {@code null}
   * @return the inventory-item DTO
   */
  @Mapping(target = "jobOrderRest", expression = "java(jobOrderRest(inventoryItem))")
  @Mapping(target = "missionRest", expression = "java(missionRest(inventoryItem))")
  @Mapping(target = "owningSquadron", source = "owningOrgUnit")
  @Mapping(target = "canEdit", expression = "java(resolveCanEdit(inventoryItem))")
  @Mapping(target = "relocationPending", ignore = true)
  @Mapping(target = "relocationLocked", ignore = true)
  @Mapping(target = "withVersion", ignore = true)
  @Mapping(target = "withMissionAllocations", ignore = true)
  public abstract InventoryItemDto toDto(InventoryItem inventoryItem);

  /**
   * Maps one job-order slice to its outbound chip DTO, flattening the earmarked order to its id and
   * display id.
   *
   * @param allocation the job-order slice; {@code null} returns {@code null}.
   * @return the populated slice DTO.
   */
  @Nullable
  public JobOrderAllocationDto jobOrderAllocationToDto(
      @Nullable InventoryJobOrderAllocation allocation) {
    if (allocation == null) {
      return null;
    }
    JobOrderEarmark jobOrder =
        allocation.getJobOrderId() == null
            ? null
            : earmarkTargets.jobOrder(allocation.getJobOrderId());
    return new JobOrderAllocationDto(
        allocation.getJobOrderId(),
        jobOrder == null ? null : jobOrder.displayId(),
        allocation.getAmount());
  }

  /**
   * Maps one mission slice to its outbound chip DTO, flattening the earmarked mission to its id,
   * name and planned start as the caller is shown them: without name and planned start for a
   * mission the caller may not read (REQ-INV-027).
   *
   * @param allocation the mission slice; {@code null} returns {@code null}.
   * @return the populated slice DTO.
   */
  @Nullable
  public MissionAllocationDto missionAllocationToDto(
      @Nullable InventoryMissionAllocation allocation) {
    if (allocation == null) {
      return null;
    }
    MissionEarmark mission =
        allocation.getMissionId() == null
            ? null
            : earmarkTargets.shownMission(allocation.getMissionId());
    return new MissionAllocationDto(
        allocation.getMissionId(),
        mission == null ? null : mission.name(),
        mission == null ? null : mission.plannedStartTime(),
        allocation.getAmount());
  }

  /**
   * Maps one donation slice to its outbound chip DTO, flattening the pledge to its id and the name
   * of the unit it is made to.
   *
   * @param allocation the donation slice; {@code null} returns {@code null}.
   * @return the populated slice DTO.
   */
  @Nullable
  public DonationAllocationDto donationAllocationToDto(
      @Nullable InventoryDonationAllocation allocation) {
    if (allocation == null) {
      return null;
    }
    DonationEarmark donation =
        allocation.getDonationId() == null
            ? null
            : earmarkTargets.donation(allocation.getDonationId());
    return new DonationAllocationDto(
        allocation.getDonationId(),
        donation == null ? null : donation.receivingUnitName(),
        allocation.getAmount());
  }

  /** Nested mapping for the item's {@link Location} (used as {@code uses} target). */
  @Mapping(target = "starmapObjectId", source = "id")
  @Mapping(target = "p4kName", ignore = true)
  @Mapping(target = "p4kNameDe", ignore = true)
  @Mapping(target = "uexName", ignore = true)
  public abstract LocationDto locationToDto(Location location);

  /**
   * Projects a {@link GameItem} into the slim Lager reference DTO: id, display name, manufacturer
   * name, kind name, for a ship component its type, size, grade and class (REQ-INV-029,
   * REQ-INV-061, REQ-INV-062), and whether the P4K retired it (REQ-P4K-013).
   *
   * <p>Dereferences the lazy {@code manufacturer} association, so it must be fetched or the session
   * still open.
   *
   * @param gameItem the catalogue entity; {@code null} returns {@code null}
   * @return the reference DTO, or {@code null} for a {@code null} input
   */
  @Nullable
  public InventoryGameItemReferenceDto gameItemToReferenceDto(@Nullable GameItem gameItem) {
    if (gameItem == null) {
      return null;
    }
    String manufacturer =
        gameItem.getManufacturer() != null ? gameItem.getManufacturer().getName() : null;
    String kind = gameItem.getKind() != null ? gameItem.getKind().name() : null;
    ManufacturerRefDto manufacturerRef = ManufacturerRefDto.of(gameItem.getManufacturer());
    ShipComponentType componentType = ShipComponentType.fromWikiType(gameItem.getWikiType());
    if (componentType == null) {
      return new InventoryGameItemReferenceDto(
          gameItem.getId(),
          gameItem.getName(),
          manufacturer,
          kind,
          null,
          null,
          null,
          null,
          gameItem.isP4kRetired(),
          gameItem.getNameDe(),
          manufacturerRef);
    }
    ShipComponentClass itemClass = gameItem.getItemClass();
    return new InventoryGameItemReferenceDto(
        gameItem.getId(),
        gameItem.getName(),
        manufacturer,
        kind,
        componentType.name(),
        gameItem.getSizeClass(),
        StringNormalization.trimToNull(gameItem.getGrade()),
        itemClass != null ? itemClass.name() : null,
        gameItem.isP4kRetired(),
        gameItem.getNameDe(),
        manufacturerRef);
  }

  /**
   * Computes the SCU-rounded job-order remainder of an entry ({@code amount − Σ slice amounts}).
   *
   * <p>A negative value is returned as-is so a corrupt state surfaces rather than being masked.
   *
   * @param item the entry; never {@code null}
   * @return the rounded remainder
   */
  public Double jobOrderRest(@NotNull InventoryItem item) {
    double allocated =
        item.getJobOrderAllocations().stream()
            .mapToDouble(a -> a.getAmount() == null ? 0.0 : a.getAmount())
            .sum();
    return rest(item.getAmount(), allocated);
  }

  /**
   * The still-unallocated mission remainder of an entry ({@code amount − Σ slice amounts}),
   * SCU-rounded; the value the UI renders as the mission rest-chip.
   *
   * @param item the entry whose mission remainder to compute; never {@code null}.
   * @return the rounded remainder.
   */
  public Double missionRest(@NotNull InventoryItem item) {
    double allocated =
        item.getMissionAllocations().stream()
            .mapToDouble(a -> a.getAmount() == null ? 0.0 : a.getAmount())
            .sum();
    return rest(item.getAmount(), allocated);
  }

  /**
   * Computes an entry's SCU-rounded remainder in one allocation dimension.
   *
   * @param amount the entry's total amount, or {@code null} (treated as 0)
   * @param allocated the summed slice amount already allocated
   * @return {@code amount − allocated}, SCU-rounded
   */
  private Double rest(Double amount, double allocated) {
    double total = amount == null ? 0.0 : amount;
    return ScuAmounts.roundToScuScale(total - allocated);
  }
}
