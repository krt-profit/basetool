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

package de.greluc.krt.profit.basetool.backend.app.web;

import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryProperties;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderAssigneeLookup;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderCreationOptions;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderWorkspaceAccess;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipQueryService;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.purchasing.api.PurchasingTabAccess;
import de.greluc.krt.profit.basetool.backend.purchasing.api.PurchasingTabAccess.PurchasingTabGrants;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.ActiveOrgUnitContext;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.supply.api.SupplyTabAccess;
import de.greluc.krt.profit.basetool.backend.supply.api.SupplyTabAccess.SupplyTabGrants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only surface for the caller's own context: the effective org unit, the capability flags, the
 * pinnable org units and the combined layout answer.
 *
 * <p>The active org unit is chosen in the frontend and relayed on every call via the {@code
 * X-Active-Org-Unit-Id} header.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class MeController {

  private final RequestScopeResolver requestScopeResolver;
  private final AccessGateService accessGateService;

  /** Answers role questions through the configured hierarchy rather than by literal match. */
  private final AuthHelperService authHelperService;

  private final OrgUnitMembershipQueryService orgUnitMembershipQueryService;

  private final UserService userService;

  /** Supplies the unread-notification count of the layout read. */
  private final NotificationService notificationService;

  /** Supplies the server switch of the „gestohlen" marker. */
  private final InventoryProperties inventoryProperties;

  /** Answers whether the caller holds a job-order assignee entry. */
  private final JobOrderAssigneeLookup jobOrderAssigneeLookup;

  private final JobOrderCreationOptions jobOrderCreationOptions;
  private final JobOrderWorkspaceAccess jobOrderWorkspaceAccess;

  /** Decides the supply tabs the caller may open. */
  private final SupplyTabAccess supplyTabAccess;

  /** Decides the purchasing tabs the caller may open. */
  private final PurchasingTabAccess purchasingTabAccess;

  /**
   * Returns the effective org-unit context of this request (REQ-ORG-024): the honoured pin of any
   * kind, otherwise a member's only org unit, all of a member's several units, every unit for an
   * admin, or none.
   *
   * @return current effective org-unit context; never {@code null}.
   */
  @NotNull
  @GetMapping("/org-units/me/active")
  public ActiveOrgUnitResponse getActiveOrgUnit() {
    return activeOrgUnit();
  }

  /**
   * Resolves the effective org-unit context for {@link #getActiveOrgUnit()} and {@link #getLayout}.
   *
   * @return current effective org-unit context
   */
  private @NotNull ActiveOrgUnitResponse activeOrgUnit() {
    ActiveOrgUnitContext context = requestScopeResolver.currentActiveContext();
    return new ActiveOrgUnitResponse(context.orgUnitId(), context.kind());
  }

  /**
   * Returns the caller's UI capability flags, which decide the visible menu entries and page
   * redirects.
   *
   * <p>The {@code isLogisticianOrAbove} / {@code isMissionManagerOrAbove} / {@code isAdmin} flags
   * reflect authorisation through the role hierarchy, unlike {@code UserDto}'s Staffel-membership
   * flags, which are {@code false} for admins (REQ-SEC-030).
   *
   * @return the caller's UI capability flags; never {@code null}.
   */
  @NotNull
  @GetMapping("/me/capabilities")
  @Operation(
      summary = "Per-principal UI capability flags (blueprint overview, job orders, bank staff).")
  public CapabilitiesResponse getCapabilities() {
    return capabilities();
  }

  /**
   * Computes the capability flags for {@link #getCapabilities()} and {@link #getLayout}.
   *
   * @return the caller's UI capability flags
   */
  private @NotNull CapabilitiesResponse capabilities() {
    boolean officerHere = requestScopeResolver.canActAsOfficerInActiveContext();
    SupplyTabGrants supplyTabs = supplyTabAccess.current();
    PurchasingTabGrants purchasingTabs = purchasingTabAccess.current();
    return new CapabilitiesResponse(
        requestScopeResolver.canAccessBlueprintOverview(),
        requestScopeResolver.canViewJobOrders(),
        requestScopeResolver.canViewOwnJobOrders(),
        holdsAssigneeEntry(),
        authHelperService.hasReachableRole(Roles.authority(Roles.BANK_EMPLOYEE)),
        authHelperService.hasReachableRole(Roles.authority(Roles.BANK_MANAGEMENT)),
        accessGateService.canActAsLogisticianInActiveContext(),
        requestScopeResolver.canActAsMissionManagerInActiveContext(),
        authHelperService.isAdmin(),
        inventoryProperties.stolenMarkingEnabled(),
        officerHere,
        officerHere,
        officerHere,
        officerHere,
        officerHere,
        accessGateService.canActAsOfficerAnywhere(),
        supplyTabs.incoming(),
        supplyTabs.stats(),
        purchasingTabs.partners(),
        purchasingTabs.delegates(),
        purchasingTabs.report(),
        jobOrderWorkspaceAccess.canViewWorkspace(),
        jobOrderWorkspaceAccess.canViewUnitWork(),
        jobOrderCreationOptions.canCreate(),
        authHelperService.adminSecondFactorRequired());
  }

  /**
   * Whether the caller holds an assignee entry on any job order; independent of the pinned unit.
   *
   * @return {@code true} iff the caller is an assignee of at least one order
   */
  private boolean holdsAssigneeEntry() {
    return authHelperService
        .currentUserId()
        .map(jobOrderAssigneeLookup::holdsAnyEntry)
        .orElse(false);
  }

  /**
   * Returns the org units the caller may pin as their active context, sorted OL, Bereich, Staffel,
   * SK, then by name.
   *
   * <p>Admins get every active unit of every kind. Others, while they hold {@code KRT Member}, get
   * their active member units plus the units reached through a Bereich or OL leadership seat, and
   * without it no unit (REQ-ORG-015, REQ-ORG-032).
   *
   * @param jwt the caller's JWT; never {@code null} thanks to the {@code @PreAuthorize}.
   * @return the pinnable options; never {@code null}, possibly empty for a membership-less
   *     non-admin.
   */
  @GetMapping("/org-units/me/switchable")
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  @Operation(
      summary = "List the org units the caller may pin as their active context",
      description =
          "Admins get every active org unit of all four kinds; everyone else, while holding KRT"
              + " Member, gets the active units they belong to or reach through a Bereich/OL seat,"
              + " and no unit without it. Encapsulates the branch both clients would otherwise"
              + " duplicate.")
  @ApiResponses(
      value = {@ApiResponse(responseCode = "200", description = "Pinnable org-unit options")})
  public List<OrgUnitMembershipOptionDto> getPinnableOrgUnits(@AuthenticationPrincipal Jwt jwt) {
    return pinnableOrgUnits(jwt);
  }

  /**
   * Lists the pinnable org units for {@link #getPinnableOrgUnits(Jwt)} and {@link #getLayout}.
   *
   * @param jwt the caller's JWT
   * @return the pinnable options, possibly empty
   */
  private List<OrgUnitMembershipOptionDto> pinnableOrgUnits(Jwt jwt) {
    if (authHelperService.isAdmin()) {
      return orgUnitMembershipQueryService.listAllPinnableOptions();
    }
    return authHelperService.holdsKrtMember()
        ? orgUnitMembershipQueryService.listPickerOptionsWithDescendants(
            userService.getUserIdFromJwt(jwt))
        : List.of();
  }

  /**
   * Returns everything the page layout needs in one read-only transaction: {@link
   * #getActiveOrgUnit()}, {@link #getPinnableOrgUnits(Jwt)}, {@link #getCapabilities()} and the
   * unread-notification count.
   *
   * <p>Answers match the individual endpoints; the call succeeds or fails as a whole (ADR-0151).
   *
   * @param jwt the caller's JWT; never {@code null} thanks to the class-level {@code @PreAuthorize}
   * @param callerId the caller's id as the notification endpoints resolve it
   * @return the caller's layout context; never {@code null}
   */
  @NotNull
  @GetMapping("/me/layout")
  @Transactional(readOnly = true)
  @Operation(
      summary = "The caller's layout context in one read",
      description =
          "Active org unit, pinnable org units, capability flags and unread-notification count -"
              + " the same answers as /org-units/me/active, /org-units/me/switchable,"
              + " /me/capabilities and /notifications/unread-count, in one read-only transaction.")
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "200", description = "The caller's layout context"),
        @ApiResponse(responseCode = "401", description = "Authentication required")
      })
  public LayoutResponse getLayout(@AuthenticationPrincipal Jwt jwt, @CurrentUserId UUID callerId) {
    ActiveOrgUnitResponse active = activeOrgUnit();
    return new LayoutResponse(
        active.orgUnitId(),
        active.context(),
        pinnableOrgUnits(jwt),
        capabilities(),
        notificationService.unreadCount(callerId));
  }

  /**
   * Response for {@code GET /api/v1/org-units/me/active}: the resolved effective org-unit context
   * for the current request.
   *
   * @param orgUnitId the one org unit the context covers, or {@code null} when it covers several or
   *     none
   * @param context what the context covers; never {@code null}
   */
  public record ActiveOrgUnitResponse(
      @Nullable UUID orgUnitId, @NotNull ActiveOrgUnitContext.Kind context) {}

  /**
   * Response for {@code GET /api/v1/me/capabilities}: per-principal UI capability flags.
   *
   * @param canSeeBlueprintOverview whether the caller may open the org-unit blueprint overview
   *     (admin, officer or Spezialkommando lead)
   * @param canViewJobOrders whether the caller may enter the Job-Order area (admin or member of a
   *     active Profit-hierarchy org unit)
   * @param canViewOwnJobOrders whether the caller may view orders their own org unit requested
   *     (admin or any org-unit member; REQ-ORDERS-023)
   * @param canViewAssignedJobOrders whether the caller holds an assignee entry on at least one
   *     order, which opens the order list to them without profit access (REQ-ORDERS-040); not
   *     affected by the pinned unit
   * @param canViewBankStaff whether the caller holds {@code BANK_EMPLOYEE} or above
   * @param canManageBank whether the caller holds {@code BANK_MANAGEMENT}
   * @param isLogisticianOrAbove whether the caller holds a Logistician grant in the active context:
   *     in the pinned unit, or in any unit when none is pinned; {@code true} for an admin; gates
   *     the Lager, refinery and Auftrag write controls
   * @param isMissionManagerOrAbove whether the caller holds a Mission Manager grant in the active
   *     context: in the pinned unit, or in any unit when none is pinned; {@code true} for an admin;
   *     gates the mission and operation management
   * @param isAdmin whether the caller holds {@code ADMIN}
   * @param canMarkStolen whether stock may be booked in as, marked or unmarked „gestohlen" now
   *     (REQ-INV-053); a server switch, the same for every caller
   * @param hasOfficerReach whether the caller holds officer reach in the active context: in the
   *     pinned unit, or in any unit when none is pinned; {@code true} for an admin (REQ-SEC-047)
   * @param canOpenLeitung whether the Leitung page is offered in the active context
   * @param canSeeHangarOwnerDetails whether hangar owner details are offered in the active context
   * @param canManageJobOrders whether the officer job-order writes are offered in the active
   *     context
   * @param canManageMissionFinance whether mission finance and owner change are offered in the
   *     active context
   * @param canActAsOfficerAnywhere whether the caller holds officer reach in at least one unit,
   *     whatever unit is pinned; {@code true} for an admin
   * @param canViewSupplyIncoming whether „Eingehende Spenden" is offered: the supply surface is on
   *     and the caller manages, or as an admin reaches, an active unit that accepts donations;
   *     whatever unit is pinned (ADR-0329)
   * @param canViewSupplyStats whether the donation statistics are offered: the supply surface is on
   *     and the caller belongs to the governing leadership or manages at least one unit; whatever
   *     unit is pinned
   * @param canViewPurchasingPartners whether the partners are offered: the purchasing surface is on
   *     and the caller is an active trade delegate or the governing leadership
   * @param canViewPurchasingDelegates whether the trade delegates are offered: the purchasing
   *     surface is on and the caller is the governing leadership
   * @param canViewPurchasingReport whether the purchasing report is offered: the purchasing surface
   *     is on and the caller is a delegate, the governing leadership, bank staff or the lead or a
   *     Logistician of a unit
   * @param canViewOrderWorkspace whether the shared permitted-order workspace is offered
   * @param canViewOrderUnitWork whether current units have a responsible or supporting work view
   * @param canCreateJobOrders whether the current context has at least one authorized create pair
   * @param adminSecondFactorRequired whether the caller holds the stored {@code ADMIN} role but the
   *     token withholds it for want of an attested second factor, so a sign-in with the second
   *     factor would grant it (REQ-SEC-082)
   */
  public record CapabilitiesResponse(
      boolean canSeeBlueprintOverview,
      boolean canViewJobOrders,
      boolean canViewOwnJobOrders,
      boolean canViewAssignedJobOrders,
      boolean canViewBankStaff,
      boolean canManageBank,
      boolean isLogisticianOrAbove,
      boolean isMissionManagerOrAbove,
      boolean isAdmin,
      boolean canMarkStolen,
      boolean hasOfficerReach,
      boolean canOpenLeitung,
      boolean canSeeHangarOwnerDetails,
      boolean canManageJobOrders,
      boolean canManageMissionFinance,
      boolean canActAsOfficerAnywhere,
      boolean canViewSupplyIncoming,
      boolean canViewSupplyStats,
      boolean canViewPurchasingPartners,
      boolean canViewPurchasingDelegates,
      boolean canViewPurchasingReport,
      boolean canViewOrderWorkspace,
      boolean canViewOrderUnitWork,
      boolean canCreateJobOrders,
      boolean adminSecondFactorRequired) {}

  /**
   * Response for {@code GET /api/v1/me/layout}: the four layout answers in one payload.
   *
   * @param activeOrgUnitId the one org unit the effective context covers; {@code null} when it
   *     covers several units or none
   * @param activeContext what the effective context covers; never {@code null}
   * @param orgUnits the pinnable org units; never {@code null}, possibly empty
   * @param capabilities the caller's capability flags; never {@code null}
   * @param unreadNotifications the caller's unread-notification count
   */
  public record LayoutResponse(
      @Nullable UUID activeOrgUnitId,
      @NotNull ActiveOrgUnitContext.Kind activeContext,
      @NotNull List<OrgUnitMembershipOptionDto> orgUnits,
      @NotNull CapabilitiesResponse capabilities,
      long unreadNotifications) {}
}
