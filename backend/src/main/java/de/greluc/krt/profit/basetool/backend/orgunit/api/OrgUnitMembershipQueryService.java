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

package de.greluc.krt.profit.basetool.backend.orgunit.api;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only queries of the org-unit membership domain: picker options, membership projections and
 * the Staffel accessors behind the authorization gates (REQ-ORG-017). Writes live in {@link
 * OrgUnitMembershipService}.
 *
 * <p>Read-only transactional so the DTO projections can read the lazy {@code user.effectiveName}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrgUnitMembershipQueryService {

  private final OrgUnitMembershipRepository membershipRepository;
  private final SquadronRepository squadronRepository;
  private final SpecialCommandRepository specialCommandRepository;
  private final OrgUnitRepository orgUnitRepository;
  private final OrgUnitCascadeService orgUnitCascadeService;
  private final SpecialCommandService specialCommandService;
  private final StaffelMembershipResolver staffelMembershipResolver;
  private final OrgUnitMembershipMapper orgUnitMembershipMapper;
  private final OrgUnitSeatEligibility seatEligibility;
  private final ProfitHierarchyService profitHierarchy;

  /**
   * Lists current eligible responsibility targets, including the Profit area itself.
   *
   * @return active targets from the unique Profit hierarchy
   */
  public List<OrgUnitMembershipOptionDto> listProfitResponsibleOptions() {
    java.util.Set<UUID> eligibleIds = profitHierarchy.eligibleUnitIds();
    return listAllActiveOrgUnitOptionsAllKinds().stream()
        .filter(option -> eligibleIds.contains(option.orgUnitId()))
        .toList();
  }

  /**
   * Lists every active Staffel and Spezialkommando as picker options, independent of memberships;
   * backs {@code GET /api/v1/org-units/active}. Sorted like {@link #listOptionsForUser}.
   *
   * @return active Squadron + SpecialCommand options; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listAllActiveOptions() {
    List<OrgUnitMembershipOptionDto> options = new ArrayList<>();
    for (Squadron s : squadronRepository.findAllByActiveTrue()) {
      options.add(
          new OrgUnitMembershipOptionDto(
              s.getId(), s.getName(), s.getShorthand(), OrgUnitKind.SQUADRON));
    }
    for (SpecialCommand sc : specialCommandRepository.findAllByActiveTrue()) {
      options.add(
          new OrgUnitMembershipOptionDto(
              sc.getId(), sc.getName(), sc.getShorthand(), OrgUnitKind.SPECIAL_COMMAND));
    }
    options.sort(
        Comparator.<OrgUnitMembershipOptionDto, Integer>comparing(
                o -> o.kind() == OrgUnitKind.SQUADRON ? 0 : 1)
            .thenComparing(
                o -> o.orgUnitName() == null ? "" : o.orgUnitName(),
                String.CASE_INSENSITIVE_ORDER));
    return options;
  }

  /**
   * Lists every active org unit of all four kinds as picker options, ordered Staffel, SK, Bereich,
   * OL and alphabetically within each (REQ-ORG-019).
   *
   * <p>Consumers group options by {@link OrgUnitMembershipOptionDto#kind()}.
   *
   * @return active org-unit options across all four kinds; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listAllActiveOrgUnitOptionsAllKinds() {
    List<OrgUnitMembershipOptionDto> options = new ArrayList<>(listAllActiveOptions());
    orgUnitRepository.findActiveBereiche().stream()
        .sorted(Comparator.comparing(OrgUnit::getName, String.CASE_INSENSITIVE_ORDER))
        .forEach(b ->
            options.add(
                new OrgUnitMembershipOptionDto(
                    b.getId(), b.getName(), b.getShorthand(), OrgUnitKind.BEREICH)));
    orgUnitRepository.findActiveOrganisationsleitung().stream()
        .sorted(Comparator.comparing(OrgUnit::getName, String.CASE_INSENSITIVE_ORDER))
        .forEach(ol ->
            options.add(
                new OrgUnitMembershipOptionDto(
                    ol.getId(),
                    ol.getName(),
                    ol.getShorthand(),
                    OrgUnitKind.ORGANISATIONSLEITUNG)));
    return options;
  }

  /**
   * Lists every active org unit an admin may pin in the active-context switcher, in the top-down
   * order of {@link #listPickerOptionsWithDescendants(UUID)} (OL &rarr; Bereich &rarr; Staffel
   * &rarr; SK). Backs the admin branch of {@code GET /api/v1/org-units/me/switchable}.
   *
   * @return every active org unit as a pinnable option; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listAllPinnableOptions() {
    List<OrgUnitMembershipOptionDto> options =
        new ArrayList<>(listAllActiveOrgUnitOptionsAllKinds());
    options.sort(pickerOrder());
    return options;
  }

  /**
   * Lists the user's Staffel and Spezialkommando memberships as picker options, Staffel first then
   * SKs by name; backs {@code GET /api/v1/users/{userId}/memberships}.
   *
   * <p>Lists the stored memberships, those on deactivated units included, for the administration's
   * member views (REQ-ORG-032); the pickers read {@link #listDirectMembershipOptions(UUID)}.
   * Bereich and OL memberships, and rows whose stored kind disagrees with the org unit, are
   * skipped. An unknown user yields an empty list.
   *
   * @param userId the user whose memberships to enumerate; never {@code null}.
   * @return picker-friendly DTOs for each membership; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listOptionsForUser(@NotNull UUID userId) {
    List<OrgUnitMembership> rows = membershipRepository.findAllByIdUserId(userId);
    if (rows.isEmpty()) {
      return new ArrayList<>();
    }
    Map<UUID, OrgUnit> units = loadOrgUnitsById(rows);
    List<OrgUnitMembershipOptionDto> options = new ArrayList<>(rows.size());
    for (OrgUnitMembership row : rows) {
      OrgUnit unit = units.get(row.getId().getOrgUnitId());
      if (unit == null || unit.getKind() != row.getKind() || !row.getKind().isTenantUnit()) {
        continue;
      }
      options.add(
          new OrgUnitMembershipOptionDto(
              unit.getId(), unit.getName(), unit.getShorthand(), row.getKind()));
    }
    options.sort(
        Comparator.<OrgUnitMembershipOptionDto, Integer>comparing(
                o -> o.kind() == OrgUnitKind.SQUADRON ? 0 : 1)
            .thenComparing(
                o -> o.orgUnitName() == null ? "" : o.orgUnitName(),
                String.CASE_INSENSITIVE_ORDER));
    return options;
  }

  /**
   * Returns the active org-unit ids the user is a direct member of, across all kinds and without
   * the leadership cascade: a membership on a deactivated unit confers nothing (REQ-ORG-032).
   *
   * @param userId the user whose direct memberships to enumerate; never {@code null}.
   * @return the org-unit ids of the user's direct memberships on active units across all kinds;
   *     never {@code null}, possibly empty.
   */
  @NotNull
  public Set<UUID> findDirectMembershipOrgUnitIds(@NotNull UUID userId) {
    return membershipRepository.findActiveOrgUnitIdsByUserId(userId);
  }

  /**
   * Returns the users who are direct members of an org unit of any kind, without the leadership
   * cascade (REQ-XCH-045).
   *
   * @param orgUnitId the org unit; never {@code null}.
   * @return the user ids; never {@code null}, empty for an unknown unit.
   */
  @NotNull
  public Set<UUID> findDirectMemberUserIds(@NotNull UUID orgUnitId) {
    Set<UUID> ids = new LinkedHashSet<>();
    for (OrgUnitMembership row : membershipRepository.findAllByIdOrgUnitId(orgUnitId)) {
      ids.add(row.getId().getUserId());
    }
    return ids;
  }

  /**
   * Batched {@link #findDirectMemberUserIds(UUID)}: the users who are direct members of any of the
   * given org units, in one query (REQ-XCH-054).
   *
   * @param orgUnitIds the org units; never {@code null}.
   * @return the distinct user ids; never {@code null}, empty for no unit.
   */
  @NotNull
  public Set<UUID> findDirectMemberUserIdsOfUnits(@NotNull Collection<UUID> orgUnitIds) {
    return orgUnitIds.isEmpty()
        ? Set.of()
        : membershipRepository.findDistinctUserIdsByOrgUnitIdIn(orgUnitIds);
  }

  /**
   * Batched {@link #listDirectMembershipOptions(UUID)}: each user's direct memberships on active
   * units across all four kinds as named picker options in the same order, read in two queries for
   * the whole set (REQ-DATA-003, REQ-XCH-054, REQ-ORG-032).
   *
   * @param userIds the users; never {@code null}.
   * @return the options per user; a user without a direct membership on an active unit is absent.
   */
  @NotNull
  public Map<UUID, List<OrgUnitMembershipOptionDto>> listDirectMembershipOptionsByUser(
      @NotNull Collection<UUID> userIds) {
    if (userIds.isEmpty()) {
      return new HashMap<>();
    }
    List<OrgUnitMembership> rows =
        membershipRepository.findAllByIdUserIdInAndKindIn(
            userIds, EnumSet.allOf(OrgUnitKind.class));
    Map<UUID, OrgUnit> units =
        orgUnitRepository
            .findAllById(rows.stream().map(r -> r.getId().getOrgUnitId()).distinct().toList())
            .stream()
            .collect(Collectors.toMap(OrgUnit::getId, Function.identity()));
    Map<UUID, List<OrgUnitMembershipOptionDto>> options = new HashMap<>();
    for (OrgUnitMembership row : rows) {
      OrgUnit unit = units.get(row.getId().getOrgUnitId());
      if (unit != null && unit.isActive()) {
        options
            .computeIfAbsent(row.getId().getUserId(), _ -> new ArrayList<>())
            .add(toOption(unit));
      }
    }
    options.values().forEach(list -> list.sort(pickerOrder()));
    return options;
  }

  /**
   * Returns the org-unit ids in which the user is a Logistician: the units whose membership makes
   * them one by {@link OrgUnitMembership#isLogisticianOfOwnUnit()}, plus the units below a Bereich
   * or Organisationsleitung they are one of (REQ-SEC-005, REQ-XCH-043). Without {@code KRT Member}
   * no membership confers it, flag and rank alike (REQ-SEC-015), and a membership on a deactivated
   * unit confers it neither (REQ-ORG-032).
   *
   * @param userId the user whose memberships to read; never {@code null}.
   * @return the org-unit ids; never {@code null}, possibly empty.
   */
  @NotNull
  public Set<UUID> findLogisticianOrgUnitIds(@NotNull UUID userId) {
    if (!seatEligibility.holdsKrtMember(userId)) {
      return Set.of();
    }
    return orgUnitCascadeService.grantedUnits(
        membershipRepository.findAllOnActiveOrgUnitsByIdUserId(userId),
        OrgUnitMembership::isLogisticianOfOwnUnit);
  }

  /**
   * Returns the org-unit ids whose own membership makes the user a Logistician of that unit, by
   * {@link OrgUnitMembership#isLogisticianOfOwnUnit()} and without the cascade of a Bereich or
   * Organisationsleitung membership to the units below it (REQ-XCH-043). Without {@code KRT Member}
   * no membership confers it (REQ-SEC-015), and a membership on a deactivated unit confers it
   * neither (REQ-ORG-032).
   *
   * @param userId the user whose memberships to read; never {@code null}.
   * @return the org-unit ids; never {@code null}, possibly empty.
   */
  @NotNull
  @Unmodifiable
  public Set<UUID> findLogisticianOrgUnitIdsByOwnMembership(@NotNull UUID userId) {
    if (!seatEligibility.holdsKrtMember(userId)) {
      return Set.of();
    }
    return membershipRepository.findAllOnActiveOrgUnitsByIdUserId(userId).stream()
        .filter(OrgUnitMembership::isLogisticianOfOwnUnit)
        .map(membership -> membership.getId().getOrgUnitId())
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Returns the org-unit ids the user directly belongs to and is a Logistician of: the units of
   * {@link #findLogisticianOrgUnitIds(UUID)} that are also among {@link
   * #findDirectMembershipOrgUnitIds(UUID)}, so a Bereich or Organisationsleitung reach counts only
   * over a unit the user is a member of.
   *
   * @param userId the user whose memberships to read; never {@code null}.
   * @return the org-unit ids; never {@code null}, possibly empty.
   */
  @NotNull
  public Set<UUID> findDirectLogisticianOrgUnitIds(@NotNull UUID userId) {
    Set<UUID> logistician = findLogisticianOrgUnitIds(userId);
    if (logistician.isEmpty()) {
      return new LinkedHashSet<>();
    }
    Set<UUID> direct = new LinkedHashSet<>(logistician);
    direct.retainAll(findDirectMembershipOrgUnitIds(userId));
    return direct;
  }

  /**
   * Lists the user's direct memberships on active units across all four kinds as named picker
   * options, ordered OL, Bereich, Staffel, SK and then by name, so the first element is the primary
   * unit. Backs the bank counterparty org-unit picker (REQ-BANK-044, REQ-ORG-032).
   *
   * @param userId the user whose direct memberships to enumerate; never {@code null}.
   * @return picker-friendly DTOs across all four kinds; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listDirectMembershipOptions(@NotNull UUID userId) {
    return listMembershipOptions(findDirectMembershipOrgUnitIds(userId));
  }

  /**
   * Lists the owner's active direct memberships available in a personal owner picker.
   *
   * @param userId the owner
   * @return the stampable options in picker order, empty without the stored KRT Member role
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listOwnerMembershipOptions(@NotNull UUID userId) {
    return listMembershipOptions(seatEligibility.findStampableOrgUnitIds(userId));
  }

  private List<OrgUnitMembershipOptionDto> listMembershipOptions(Set<UUID> ids) {
    if (ids.isEmpty()) {
      return new ArrayList<>();
    }
    List<OrgUnitMembershipOptionDto> options = new ArrayList<>(ids.size());
    for (OrgUnit orgUnit : orgUnitRepository.findAllById(ids)) {
      options.add(
          new OrgUnitMembershipOptionDto(
              orgUnit.getId(), orgUnit.getName(), orgUnit.getShorthand(), orgUnit.getKind()));
    }
    options.sort(pickerOrder());
    return options;
  }

  /**
   * Resolves the user's primary direct org-unit membership: the first of {@link
   * #listDirectMembershipOptions(UUID)} (REQ-BANK-044).
   *
   * @param userId the user whose primary membership to resolve; never {@code null}.
   * @return the primary org-unit id, or empty when the user has no direct membership on an active
   *     unit.
   */
  public Optional<UUID> findPrimaryDirectMembershipOrgUnitId(@NotNull UUID userId) {
    return listDirectMembershipOptions(userId).stream()
        .findFirst()
        .map(OrgUnitMembershipOptionDto::orgUnitId);
  }

  /**
   * Batched {@link #findPrimaryDirectMembershipOrgUnitId(UUID)}: each user's primary direct
   * membership as a picker option, read in two queries for the whole set (REQ-DATA-003).
   *
   * @param userIds the users to resolve; never {@code null}
   * @return the primary option per user; users without a direct membership are absent
   */
  @NotNull
  public Map<UUID, OrgUnitMembershipOptionDto> findPrimaryDirectMembershipOptions(
      @NotNull Collection<UUID> userIds) {
    Map<UUID, OrgUnitMembershipOptionDto> primary = new HashMap<>();
    listDirectMembershipOptionsByUser(userIds)
        .forEach((user, options) -> primary.put(user, options.getFirst()));
    return primary;
  }

  /**
   * Projects an org unit to its picker option.
   *
   * @param orgUnit the org unit; never {@code null}
   * @return the option
   */
  private static OrgUnitMembershipOptionDto toOption(@NotNull OrgUnit orgUnit) {
    return new OrgUnitMembershipOptionDto(
        orgUnit.getId(), orgUnit.getName(), orgUnit.getShorthand(), orgUnit.getKind());
  }

  /**
   * Lists the owning-org-unit picker options and the units of the active-context switcher: the
   * user's direct memberships on active units plus the cascaded leadership reach from {@link
   * OrgUnitCascadeService#expandWithDescendants(java.util.Collection)} (REQ-ORG-016, REQ-ORG-032).
   * Deactivated units are left out, and a membership on one reaches nothing. A caller without
   * {@code KRT Member} reaches no unit (ADR-0300), so the callers ask only for a member.
   *
   * <p>Options may include Bereich and OL entries and are sorted OL, Bereich, Staffel, SK, then by
   * name.
   *
   * @param userId the user whose reachable org units to enumerate; never {@code null}
   * @return picker-friendly DTOs across all reachable kinds; never {@code null}, possibly empty
   *     when the user has no membership at all
   */
  @NotNull
  public List<OrgUnitMembershipOptionDto> listPickerOptionsWithDescendants(@NotNull UUID userId) {
    List<OrgUnitMembership> rows = membershipRepository.findAllOnActiveOrgUnitsByIdUserId(userId);
    if (rows.isEmpty()) {
      return new ArrayList<>();
    }
    Set<UUID> reach = orgUnitCascadeService.expandWithDescendants(rows);
    List<OrgUnitMembershipOptionDto> options = new ArrayList<>(reach.size());
    for (OrgUnit orgUnit : orgUnitRepository.findAllById(reach)) {
      if (orgUnit.isActive()) {
        options.add(toOption(orgUnit));
      }
    }
    options.sort(pickerOrder());
    return options;
  }

  /**
   * Orders picker options top-down by org-unit kind (OL → Bereich → Staffel → SK), then by name
   * case-insensitively.
   *
   * @return the picker comparator
   */
  private static Comparator<OrgUnitMembershipOptionDto> pickerOrder() {
    return Comparator.<OrgUnitMembershipOptionDto, Integer>comparing(o -> pickerKindOrder(o.kind()))
        .thenComparing(
            o -> o.orgUnitName() == null ? "" : o.orgUnitName(), String.CASE_INSENSITIVE_ORDER);
  }

  /**
   * Stable top-down ordering of org-unit kinds for the owning-org-unit picker (OL &rarr; Bereich
   * &rarr; Staffel &rarr; SK), so the picker fragment renders its {@code optgroup}s in hierarchy
   * order.
   *
   * @param kind the option's org-unit kind; never {@code null}.
   * @return the sort rank (0 = top of the hierarchy).
   */
  private static int pickerKindOrder(@NotNull OrgUnitKind kind) {
    return switch (kind) {
      case ORGANISATIONSLEITUNG -> 0;
      case BEREICH -> 1;
      case SQUADRON -> 2;
      case SPECIAL_COMMAND -> 3;
    };
  }

  /**
   * Lists every membership of the given Spezialkommando.
   *
   * @param specialCommandId the Spezialkommando id; never {@code null}.
   * @return the (possibly empty) list of memberships in repository insertion order.
   * @throws NotFoundException if no SK matches the given id.
   */
  public List<OrgUnitMembership> listMembers(@NotNull UUID specialCommandId) {
    SpecialCommand sc = specialCommandService.getSpecialCommandById(specialCommandId);
    return membershipRepository.findAllByIdOrgUnitId(sc.getId());
  }

  /**
   * DTO projection of {@link #listMembers(UUID)}: lists every Spezialkommando member as its
   * response DTO, mapped inside the read transaction so the lazy {@code user.effectiveName} read
   * succeeds.
   *
   * @param specialCommandId the Spezialkommando id; never {@code null}.
   * @return the membership DTOs in repository insertion order; never {@code null}, possibly empty.
   * @throws NotFoundException if no SK matches the given id.
   */
  public List<OrgUnitMembershipDto> listMemberDtos(@NotNull UUID specialCommandId) {
    return toDtos(listMembers(specialCommandId));
  }

  /**
   * Lists the user's complete membership set as response DTOs, mapped inside the read transaction;
   * backs {@code GET /api/v1/org-units/members/{id}/memberships/detail}.
   *
   * @param userId the user whose memberships to project; never {@code null}.
   * @return the user's memberships as DTOs; never {@code null}, possibly empty.
   */
  public List<OrgUnitMembershipDto> findAllMembershipDtosForUser(@NotNull UUID userId) {
    return toDtos(findAllMembershipsForUser(userId));
  }

  /**
   * Maps membership rows to their response DTOs; the rows must still be attached to the session,
   * because the mapper reads the lazy {@code user.effectiveName}.
   *
   * @param memberships the membership rows to project; never {@code null}.
   * @return the membership DTOs in the same order; never {@code null}, possibly empty.
   */
  private List<OrgUnitMembershipDto> toDtos(@NotNull List<OrgUnitMembership> memberships) {
    return memberships.stream().map(orgUnitMembershipMapper::toDto).toList();
  }

  /**
   * Returns the user's Staffel ids (up to two, REQ-ORG-017), sorted case-insensitively by name so
   * the first is the primary Staffel, as resolved by {@link
   * StaffelMembershipResolver#resolveNameSortedStaffelIds(List)}. Dangling memberships are skipped.
   *
   * @param userId the user whose Staffel memberships to resolve; never {@code null}.
   * @return the user's Staffel ids, name-sorted (primary first); never {@code null}, possibly
   *     empty.
   */
  @NotNull
  public List<UUID> findStaffelMembershipOrgUnitIds(@NotNull UUID userId) {
    return staffelMembershipResolver.resolveNameSortedStaffelIds(
        membershipRepository.findAllByIdUserIdAndKind(userId, OrgUnitKind.SQUADRON));
  }

  /**
   * Returns the user's primary Staffel id, the first of {@link
   * #findStaffelMembershipOrgUnitIds(UUID)}; consistent with {@code UserDto.squadron}.
   *
   * @param userId the user whose primary Staffel to resolve; never {@code null}.
   * @return the primary Staffel's id when the user belongs to one, empty otherwise.
   */
  @NotNull
  public Optional<UUID> findStaffelMembershipOrgUnitId(@NotNull UUID userId) {
    return findStaffelMembershipOrgUnitIds(userId).stream().findFirst();
  }

  /**
   * Resolves the Staffel to record for the executing user on a job-order handover: the order's own
   * org unit when the user belongs to it, otherwise the user's primary Staffel (REQ-ORG-017).
   *
   * @param userId the executing user; never {@code null}.
   * @param orderOrgUnitId the order's responsible org-unit id, or {@code null} when the order names
   *     none.
   * @return the order-aligned executing Staffel id, or empty when the user holds no Staffel.
   */
  @NotNull
  public Optional<UUID> findExecutingStaffelForOrder(
      @NotNull UUID userId, @Nullable UUID orderOrgUnitId) {
    List<UUID> staffelIds = findStaffelMembershipOrgUnitIds(userId);
    if (orderOrgUnitId != null && staffelIds.contains(orderOrgUnitId)) {
      return Optional.of(orderOrgUnitId);
    }
    return staffelIds.stream().findFirst();
  }

  /**
   * Returns every membership row of the user, ordered like {@link #listOptionsForUser}: Staffel
   * first, then SKs by name.
   *
   * @param userId the user whose memberships to enumerate; never {@code null}.
   * @return the membership rows; never {@code null}, possibly empty.
   */
  @NotNull
  public List<OrgUnitMembership> findAllMembershipsForUser(@NotNull UUID userId) {
    List<OrgUnitMembership> rows = membershipRepository.findAllByIdUserId(userId);
    if (rows.isEmpty()) {
      return new ArrayList<>();
    }
    Map<UUID, OrgUnit> units = loadOrgUnitsById(rows);
    List<OrgUnitMembership> sorted = new ArrayList<>(rows);
    sorted.sort(
        Comparator.<OrgUnitMembership, Integer>comparing(
                m -> m.getKind() == OrgUnitKind.SQUADRON ? 0 : 1)
            .thenComparing(
                m -> {
                  OrgUnit unit = units.get(m.getId().getOrgUnitId());
                  OrgUnitKind expected =
                      m.getKind() == OrgUnitKind.SQUADRON
                          ? OrgUnitKind.SQUADRON
                          : OrgUnitKind.SPECIAL_COMMAND;
                  return unit != null && unit.getKind() == expected ? unit.getName() : "";
                },
                String.CASE_INSENSITIVE_ORDER));
    return sorted;
  }

  /**
   * Loads the org units behind the membership rows in one polymorphic {@link OrgUnitRepository}
   * batch, keyed by id; dangling ids are absent from the result.
   *
   * @param rows the membership rows whose org units to load; never {@code null}, non-empty.
   * @return the resolved org units keyed by id; never {@code null}, possibly smaller than {@code
   *     rows} when ids dangle.
   */
  @NotNull
  private Map<UUID, OrgUnit> loadOrgUnitsById(@NotNull List<OrgUnitMembership> rows) {
    List<UUID> ids = rows.stream().map(r -> r.getId().getOrgUnitId()).distinct().toList();
    return orgUnitRepository.findAllById(ids).stream()
        .collect(Collectors.toMap(OrgUnit::getId, Function.identity()));
  }
}
