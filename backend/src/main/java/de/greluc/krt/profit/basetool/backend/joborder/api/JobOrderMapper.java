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

package de.greluc.krt.profit.basetool.backend.joborder.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierMapper;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDtoRedaction;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.CentralMapperConfig;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;

/** MapStruct mapper between Job Order entities and DTOs. */
@Mapper(
    config = CentralMapperConfig.class,
    uses = {
      UserMapper.class,
      MaterialMapper.class,
      JobOrderHandoverMapper.class,
      SquadronMapper.class,
      QualityTierMapper.class
    })
public abstract class JobOrderMapper {

  protected JobOrderAuthority orderAuthority;

  /**
   * Receives current responsibility and recovery authority for order projections.
   *
   * @param authority the order module's current authority
   */
  @Autowired
  void setOrderAuthority(JobOrderAuthority authority) {
    this.orderAuthority = authority;
  }

  /**
   * The same {@link UserMapper} the generated subclass maps each assignee's {@code UserDto} with,
   * injected under its own name so {@link #mapAndSortAssignees(Set)} can seed its request memo for
   * the whole Bearbeiter list first.
   */
  protected UserMapper assigneeUserMapper;

  /**
   * Receives the assignee user mapper from the container.
   *
   * @param userMapper the container's {@link UserMapper}
   */
  @Autowired
  void setAssigneeUserMapper(UserMapper userMapper) {
    this.assigneeUserMapper = userMapper;
  }

  /** Names the clients of the origin markers, one registry read per transaction. */
  protected JobOrderClientNames clientNames;

  /**
   * Receives the client names of the origin markers from the container.
   *
   * @param names the order module's client names
   */
  @Autowired
  void setClientNames(JobOrderClientNames names) {
    this.clientNames = names;
  }

  /**
   * Maps a {@link JobOrder} entity to its outbound DTO, projecting the responsible and requesting
   * org units, including the Profit Bereich, into {@code SquadronReferenceDto} slots.
   *
   * @param jobOrder the entity to project; {@code null} returns {@code null}
   * @param authority current authority for this page
   * @return the outbound DTO
   */
  @Mapping(target = "responsibleOrgUnit", source = "responsibleOrgUnit")
  @Mapping(target = "requestingOrgUnit", source = "requestingOrgUnit")
  @Mapping(target = "items", ignore = true)
  @Mapping(target = "aggregatedMaterials", ignore = true)
  @Mapping(target = "itemHandovers", ignore = true)
  @Mapping(
      target = "responsibilityInvalid",
      expression = "java(authority.get(jobOrder.getId()).responsibilityInvalid())")
  @Mapping(
      target = "originalProfitBoundaryUnknown",
      expression = "java(jobOrder.getOriginalProfitOrgUnitId() == null)")
  @Mapping(
      target = "canTransferResponsibility",
      expression = "java(authority.get(jobOrder.getId()).canTransferResponsibility())")
  @Mapping(target = "canEdit", expression = "java(authority.get(jobOrder.getId()).canEdit())")
  @Mapping(
      target = "canEditAsRequester",
      expression = "java(authority.get(jobOrder.getId()).canEditAsRequester())")
  @Mapping(target = "canCancel", expression = "java(authority.get(jobOrder.getId()).canCancel())")
  @Mapping(target = "canReopen", expression = "java(authority.get(jobOrder.getId()).canReopen())")
  @Mapping(target = "withAssignees", ignore = true)
  @Mapping(
      target = "canManageAssignees",
      expression = "java(authority.get(jobOrder.getId()).canEdit())")
  @Mapping(target = "withCanManageAssignees", ignore = true)
  @Mapping(target = "canSeeBlueprintOwners", ignore = true)
  @Mapping(
      target = "createdClient",
      expression = "java(clientNames.nameOf(jobOrder.getCreatedByClientId()))")
  @Mapping(
      target = "commentClient",
      expression = "java(clientNames.nameOf(jobOrder.getCommentClientId()))")
  public abstract JobOrderDto toDtoWithAuthority(
      JobOrder jobOrder, @Context Map<UUID, JobOrderAuthorityFlags> authority);

  /**
   * Projects one order with its current authority.
   *
   * @param order the managed order
   * @return its complete projection, or null for an absent order
   */
  public @Nullable JobOrderDto toDto(@Nullable JobOrder order) {
    return order == null ? null : toDtoWithAuthority(order, authorityFor(List.of(order)));
  }

  /**
   * Maps a {@link JobOrderMaterial} child to its DTO, leaving the service-owned {@code
   * currentStock}, {@code claims} and {@code openAmount} unmapped.
   */
  @Mapping(target = "currentStock", ignore = true)
  @Mapping(target = "claims", ignore = true)
  @Mapping(target = "openAmount", ignore = true)
  @Mapping(target = "minQuality", expression = "java(floorOrNull(material))")
  @Mapping(target = "qualityTier", source = "qualityTier")
  @Mapping(target = "handedOverAmount", source = "creditedAmount")
  @Mapping(target = "remainingAmount", expression = "java(material.remainingAmount())")
  public abstract JobOrderMaterialDto toDto(JobOrderMaterial material);

  /**
   * Maps a {@link JobOrderAssignee} edge to its DTO, including the assigned user, note and version.
   *
   * @param assignee the assignee edge; {@code null} returns {@code null}
   * @return the assignee DTO
   */
  @Nullable
  public JobOrderAssigneeDto toDto(@Nullable JobOrderAssignee assignee) {
    return assignee == null
        ? null
        : new JobOrderAssigneeDto(
            UserDtoRedaction.toPeerShape(assigneeUserMapper.toDto(assignee.getUser())),
            assignee.getNote(),
            assignee.getVersion());
  }

  /**
   * Resolves current authority once for a page of orders.
   *
   * @param orders the concrete page
   * @return current responsibility and writer flags by order identity
   */
  public Map<UUID, JobOrderAuthorityFlags> authorityFor(@NotNull Collection<JobOrder> orders) {
    return orderAuthority.authorityFor(orders);
  }

  /**
   * Reads the floor of a line's quality tier for the legacy {@code minQuality} field.
   *
   * @param material the line; {@code null} or tier-less yields {@code null}
   * @return the floor, or {@code null} for the base tier
   */
  @Nullable
  protected Integer floorOrNull(@Nullable JobOrderMaterial material) {
    if (material == null || material.getQualityTier() == null) {
      return null;
    }
    int floor = material.getQualityTier().getMinQuality();
    return floor == 0 ? null : floor;
  }

  /**
   * Seeds the {@link UserMapper} request memo for the assignees of a whole page of orders in one go
   * (REQ-DATA-003); call it before mapping the page.
   *
   * @param orders the orders about to be mapped; never {@code null}
   */
  public void primeAssignees(@NotNull Collection<JobOrder> orders) {
    assigneeUserMapper.primeStaffelMemberships(
        orders.stream()
            .filter(o -> o.getAssignees() != null)
            .flatMap(o -> o.getAssignees().stream())
            .map(JobOrderAssignee::getUser)
            .toList());
  }

  /**
   * Maps assignee edges to a DTO list sorted case-insensitively by the assignee's effective name.
   *
   * @param assignees the assignee edges; {@code null} returns {@code null}
   * @return the sorted assignee DTOs
   */
  @Nullable
  public List<JobOrderAssigneeDto> mapAndSortAssignees(Set<JobOrderAssignee> assignees) {
    if (assignees == null) {
      return null;
    }
    assigneeUserMapper.primeStaffelMemberships(
        assignees.stream().map(JobOrderAssignee::getUser).toList());
    return assignees.stream()
        .map(this::toDto)
        .sorted(
            Comparator.comparing(
                a ->
                    (a.user() != null && a.user().effectiveName() != null)
                        ? a.user().effectiveName()
                        : "",
                String.CASE_INSENSITIVE_ORDER))
        .toList();
  }

  /**
   * Maps a set of {@link JobOrderMaterial} children into a sorted DTO list: SCU-typed materials
   * first, then alphabetical by material name (case-insensitive). The deterministic order keeps the
   * materials table stable across reloads.
   */
  @Nullable
  public List<JobOrderMaterialDto> mapAndSortMaterials(Set<JobOrderMaterial> materials) {
    if (materials == null) {
      return null;
    }
    return materials.stream()
        .map(this::toDto)
        .sorted(
            Comparator.<JobOrderMaterialDto, Integer>comparing(m ->
                    (m.material() != null && "SCU".equalsIgnoreCase(m.material().quantityType()))
                        ? 0
                        : 1)
                .thenComparing(
                    m ->
                        (m.material() != null && m.material().name() != null)
                            ? m.material().name()
                            : "",
                    String.CASE_INSENSITIVE_ORDER))
        .toList();
  }
}
