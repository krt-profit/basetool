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

package de.greluc.krt.profit.basetool.frontend.support;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader.ContextKind;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader.MeLayoutResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.CapabilitiesResponse;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import java.util.List;
import java.util.UUID;

/**
 * Builds canned {@code GET /api/v1/me/layout} answers for tests stubbing a mocked {@code
 * BackendApiClient}. Each factory leaves the parts it does not concern at their fail-closed values.
 */
public final class LayoutResponses {

  /** The backend path the layout advices read, as {@code LayoutContextLoader} calls it. */
  public static final String PATH = "/api/v1/me/layout";

  private LayoutResponses() {}

  /**
   * A layout answer carrying only the three capability flags the web layout reads.
   *
   * @param canSeeBlueprintOverview whether the blueprint availability overview is offered
   * @param canViewJobOrders whether the Job-Order area is offered
   * @param canViewOwnJobOrders whether the own-unit "Meine Aufträge" view is offered
   * @return the answer, with no org unit, no pinnable units and no unread notifications
   */
  public static MeLayoutResponse capabilities(
      boolean canSeeBlueprintOverview, boolean canViewJobOrders, boolean canViewOwnJobOrders) {
    return new MeLayoutResponse(
        null,
        null,
        List.of(),
        caps(canSeeBlueprintOverview, canViewJobOrders, canViewOwnJobOrders, false),
        0L);
  }

  /**
   * A layout answer carrying the three capability flags the web layout reads and the assignee flag.
   *
   * @param canViewJobOrders whether the Job-Order area is offered
   * @param canViewOwnJobOrders whether the own-unit "Meine Aufträge" view is offered
   * @param canViewAssignedJobOrders whether the caller holds an assignee entry
   * @return the answer, with no org unit, no pinnable units and no unread notifications
   */
  public static MeLayoutResponse orderAccess(
      boolean canViewJobOrders, boolean canViewOwnJobOrders, boolean canViewAssignedJobOrders) {
    return new MeLayoutResponse(
        null,
        null,
        List.of(),
        new CapabilitiesResponse(
            false,
            canViewJobOrders,
            canViewOwnJobOrders,
            canViewAssignedJobOrders,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            (canViewJobOrders || canViewOwnJobOrders || canViewAssignedJobOrders),
            canViewJobOrders,
            false,
            false),
        0L);
  }

  /**
   * Capability flags with the four non-officer flags as given and every officer flag off.
   *
   * @param canSeeBlueprintOverview whether the blueprint availability overview is offered
   * @param canViewJobOrders whether the Job-Order area is offered
   * @param canViewOwnJobOrders whether the own-unit "Meine Aufträge" view is offered
   * @param canMarkStolen whether the server allows the „gestohlen" marking
   * @return the capability flags
   */
  public static CapabilitiesResponse caps(
      boolean canSeeBlueprintOverview,
      boolean canViewJobOrders,
      boolean canViewOwnJobOrders,
      boolean canMarkStolen) {
    return new CapabilitiesResponse(
        canSeeBlueprintOverview,
        canViewJobOrders,
        canViewOwnJobOrders,
        false,
        false,
        false,
        canMarkStolen,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        (canViewJobOrders || canViewOwnJobOrders || false),
        canViewJobOrders,
        false,
        false);
  }

  /**
   * Capability flags with only the Mission Manager flag set, as the backend's capabilities endpoint
   * answers a caller holding that grant in the active context.
   *
   * @return the capability flags
   */
  public static CapabilitiesResponse missionManager() {
    return new CapabilitiesResponse(
        false,
        false,
        false,
        false,
        false,
        true,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        (false || false || false),
        false,
        false,
        false);
  }

  /**
   * Capability flags with only the Logistician flag set, as the backend's capabilities endpoint
   * answers a caller holding that grant in the active context.
   *
   * @return the capability flags
   */
  public static CapabilitiesResponse logistician() {
    return logistician(false);
  }

  /**
   * Capability flags with the Logistician flag set and the „gestohlen" marking switch as given.
   *
   * @param canMarkStolen whether the server allows the „gestohlen" marking
   * @return the capability flags
   */
  public static CapabilitiesResponse logistician(boolean canMarkStolen) {
    return new CapabilitiesResponse(
        false,
        false,
        false,
        false,
        true,
        false,
        canMarkStolen,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        true,
        false,
        true,
        false);
  }

  /**
   * Capability flags with only the supply and purchasing tab flags set as given.
   *
   * @param supplyIncoming whether „Eingehende Spenden" is offered
   * @param supplyStats whether the donation statistics are offered
   * @param purchasingPartners whether the purchasing partners are offered
   * @param purchasingDelegates whether the trade delegates are offered
   * @param purchasingReport whether the purchasing report is offered
   * @return the capability flags
   */
  public static CapabilitiesResponse tabs(
      boolean supplyIncoming,
      boolean supplyStats,
      boolean purchasingPartners,
      boolean purchasingDelegates,
      boolean purchasingReport) {
    return new CapabilitiesResponse(
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        supplyIncoming,
        supplyStats,
        purchasingPartners,
        purchasingDelegates,
        purchasingReport,
        false,
        false,
        false,
        (false || false || false),
        false,
        false,
        false);
  }

  /**
   * A layout answer carrying the given capability flags.
   *
   * @param capabilities the capability flags
   * @return the answer, with no org unit, no pinnable units and no unread notifications
   */
  public static MeLayoutResponse withCapabilities(CapabilitiesResponse capabilities) {
    return new MeLayoutResponse(null, null, List.of(), capabilities, 0L);
  }

  /**
   * Capability flags with only the step-up flag set as given: an admin whose token the backend does
   * not let confer the Admin role (REQ-SEC-082).
   *
   * @param adminSecondFactorRequired whether a sign-in with the second factor would grant Admin
   * @return the capability flags
   */
  public static CapabilitiesResponse adminSecondFactor(boolean adminSecondFactorRequired) {
    return new CapabilitiesResponse(
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        adminSecondFactorRequired);
  }

  /**
   * Copies one layout fixture with its explicit backend creation capability changed.
   *
   * @param layout the existing fixture
   * @param canCreate whether the backend currently offers an authorized create pair
   * @return the fixture with that one authoritative capability replaced
   */
  public static MeLayoutResponse withOrderCreation(MeLayoutResponse layout, boolean canCreate) {
    CapabilitiesResponse caps = layout.capabilities();
    return new MeLayoutResponse(
        layout.activeOrgUnitId(),
        layout.activeContext(),
        layout.orgUnits(),
        new CapabilitiesResponse(
            caps.canSeeBlueprintOverview(),
            caps.canViewJobOrders(),
            caps.canViewOwnJobOrders(),
            caps.canViewAssignedJobOrders(),
            caps.isLogisticianOrAbove(),
            caps.isMissionManagerOrAbove(),
            caps.canMarkStolen(),
            caps.hasOfficerReach(),
            caps.canOpenLeitung(),
            caps.canSeeHangarOwnerDetails(),
            caps.canManageJobOrders(),
            caps.canManageMissionFinance(),
            caps.canActAsOfficerAnywhere(),
            caps.canViewSupplyIncoming(),
            caps.canViewSupplyStats(),
            caps.canViewPurchasingPartners(),
            caps.canViewPurchasingDelegates(),
            caps.canViewPurchasingReport(),
            caps.canViewBankStaff(),
            caps.canManageBank(),
            caps.isAdmin(),
            caps.canViewOrderWorkspace(),
            caps.canViewOrderUnitWork(),
            canCreate,
            caps.adminSecondFactorRequired()),
        layout.unreadNotifications());
  }

  /**
   * A layout answer carrying only the officer flags of the active context (REQ-SEC-047).
   *
   * @param officerHere whether the caller holds officer reach in the active context
   * @return the answer, with every other capability off, no org unit, no pinnable units and no
   *     unread notifications
   */
  public static MeLayoutResponse officerReach(boolean officerHere) {
    return new MeLayoutResponse(null, null, List.of(), officerCaps(officerHere), 0L);
  }

  /**
   * A layout answer carrying the officer flags of the active context and the effective org unit.
   *
   * @param activeOrgUnitId the effective org unit, or {@code null} for none
   * @return the answer, with every non-officer capability off, no pinnable units and no unread
   *     notifications
   */
  public static MeLayoutResponse officerReachIn(UUID activeOrgUnitId) {
    return new MeLayoutResponse(
        activeOrgUnitId, kindOf(activeOrgUnitId), List.of(), officerCaps(true), 0L);
  }

  private static CapabilitiesResponse officerCaps(boolean officerHere) {
    return new CapabilitiesResponse(
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        officerHere,
        officerHere,
        officerHere,
        officerHere,
        officerHere,
        officerHere,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        false,
        (false || false || false),
        false,
        false,
        false);
  }

  /**
   * A layout answer carrying only the „gestohlen" marking switch (REQ-INV-053).
   *
   * @param canMarkStolen whether the server allows booking in as, marking and unmarking stolen
   * @return the answer, with every role capability off, no org unit, no pinnable units and no
   *     unread notifications
   */
  public static MeLayoutResponse stolenMarking(boolean canMarkStolen) {
    return new MeLayoutResponse(
        null, null, List.of(), caps(false, false, false, canMarkStolen), 0L);
  }

  /**
   * A layout answer carrying only the one org unit the backend's effective context covers.
   *
   * @param activeOrgUnitId the effective org unit, or {@code null} for none
   * @return the answer, with every capability off, no pinnable units and no unread notifications
   */
  public static MeLayoutResponse activeOrgUnit(UUID activeOrgUnitId) {
    return new MeLayoutResponse(
        activeOrgUnitId, kindOf(activeOrgUnitId), List.of(), CapabilitiesResponse.NONE, 0L);
  }

  /**
   * A layout answer carrying only the org units the caller may pin.
   *
   * @param orgUnits the pinnable org units, in switcher order
   * @return the answer, with no active org unit, every capability off and no unread notifications
   */
  public static MeLayoutResponse orgUnits(List<OrgUnitMembershipOptionDto> orgUnits) {
    return new MeLayoutResponse(null, null, List.copyOf(orgUnits), CapabilitiesResponse.NONE, 0L);
  }

  /**
   * A layout answer carrying the effective context and the org units the caller may pin.
   *
   * @param activeContext what the effective context covers
   * @param activeOrgUnitId the one org unit of an {@link ContextKind#ORG_UNIT} context, else {@code
   *     null}
   * @param orgUnits the pinnable org units, in switcher order
   * @return the answer, with every capability off and no unread notifications
   */
  public static MeLayoutResponse context(
      ContextKind activeContext, UUID activeOrgUnitId, List<OrgUnitMembershipOptionDto> orgUnits) {
    return new MeLayoutResponse(
        activeOrgUnitId, activeContext, List.copyOf(orgUnits), CapabilitiesResponse.NONE, 0L);
  }

  /**
   * The context kind the backend reports for an effective org unit in these canned answers.
   *
   * @param activeOrgUnitId the effective org unit, or {@code null}
   * @return {@link ContextKind#ORG_UNIT} for a unit, otherwise {@code null} (no kind sent)
   */
  private static ContextKind kindOf(UUID activeOrgUnitId) {
    return activeOrgUnitId != null ? ContextKind.ORG_UNIT : null;
  }
}
