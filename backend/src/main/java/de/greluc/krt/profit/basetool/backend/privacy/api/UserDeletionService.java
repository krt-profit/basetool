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

package de.greluc.krt.profit.basetool.backend.privacy.api;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.PersonalInventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.RefineryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.RoleAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.AccountErasure;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.ErasedAccountRegister;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakPresence;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserApprovalEventRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.identity.api.events.DiscordRegistrationDecidedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ResponsibleHolderTracker;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Erased;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

/**
 * Hard-deletes an {@code app_user} row with every foreign-key reference to it, in the order the
 * database constraints demand.
 *
 * <p>Runs only for an ex-member already removed from Keycloak. Every module's part is a {@link
 * UserErasureParticipant} the orchestrator runs in phase order; the orchestrator itself clears the
 * approval trail, audits the deletion and bank responsible-holder changes. The calling admin is
 * resolved through {@link UserService#getCurrentUser()}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserDeletionService implements AccountErasure {

  /**
   * I18n key of the 400 detail for deleting an account that still exists in Keycloak — by the
   * stored flag or by the live probe; the caller is told the same either way.
   */
  static final String ERROR_STILL_IN_KEYCLOAK = "error.user.still_in_keycloak";

  /**
   * Whether {@link #deleteUser(UUID, KeycloakPresenceCheck)} must verify against Keycloak that the
   * account is really gone before purging it.
   *
   * <p>An admin deletion relies on a cached flag that may be stale, so it is probed; an
   * orchestrator that deletes the Keycloak user itself afterwards waives the probe.
   */
  public enum KeycloakPresenceCheck {

    /**
     * Verify against Keycloak that the account is gone. The default, and every admin-facing path.
     */
    ENFORCED,

    /**
     * Skip the probe: the caller removes the Keycloak user as part of this same operation. Only
     * legitimate for an orchestrator that has already moved the account's identity away and will
     * delete its Keycloak user once this transaction commits.
     */
    WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER
  }

  private final ClientDirectory clientDirectory;
  private final UserRepository userRepository;
  private final UserApprovalEventRepository userApprovalEventRepository;
  private final AuditRecorder auditRecorder;

  /**
   * Registers the deleted account, so no surviving token or Keycloak user re-creates it and a
   * restore re-applies the deletion (REQ-DATA-048).
   */
  private final ErasedAccountRegister erasedAccountRegister;

  /**
   * Every module's part of the deletion, run by phase and position inside {@link
   * #deleteUser(UUID)}'s transaction.
   */
  private final List<UserErasureParticipant> erasureParticipants;

  /**
   * The authoritative answer to "is this account really gone from Keycloak?". Consulted by {@link
   * #deleteUser(UUID)} so the irreversible purge never rests on the locally cached {@code
   * in_keycloak} flag alone.
   */
  private final KeycloakService keycloakService;

  /**
   * Lazily resolved audit seam for bank responsible-holder changes, used by {@link
   * #deleteUser(UUID)} when the deleted user led an org unit (REQ-BANK-034).
   */
  private final ObjectProvider<ResponsibleHolderTracker> responsibleHolderTrackerProvider;

  /**
   * The identity seam. Consulted only for the fallback admin in {@link #deleteUser(UUID)} (the
   * currently authenticated admin when {@code findAllAdmins()} yields no other usable target), so
   * the JWT-subject resolution stays in {@link UserService}'s single canonical accessor rather than
   * being duplicated here.
   */
  private final UserService userService;

  /**
   * Publishes the event that clears the admins' notices about a pending registration this deletion
   * removes (REQ-NOTIF-012).
   */
  private final ApplicationEventPublisher eventPublisher;

  private final ProfitHierarchyService profitHierarchy;

  /**
   * Hard-deletes a user no longer present in Keycloak, keeping only the shared and historical
   * records the organisation still needs.
   *
   * <p>The account's rows are handled as follows:
   *
   * <ul>
   *   <li><b>Purged</b> ({@code DELETE} phase): warehouse rows and the offers on them, hangar,
   *       "Mein Inventar", personal blueprints, notifications and notification-rule selectors.
   *   <li><b>Reassigned to the fallback admin</b> ({@code REASSIGN}): missions with their {@code
   *       mission_ownership} companion, and refinery orders.
   *   <li><b>Unlinked</b> ({@code UNLINK}): mission managers and participants, job-order assignees
   *       and {@code material_claim.claimed_by_user_id}.
   *   <li><b>Cleared here</b>: the member's approval events and the approval back-pointers.
   *   <li><b>Registered</b>: the account's id in the erasure register (REQ-DATA-048), except the
   *       stray row of a configured gateway's service account, whose Keycloak user stays.
   *   <li><b>Left to the database</b>: every reference whose FK declares {@code ON DELETE SET NULL}
   *       or {@code CASCADE}.
   * </ul>
   *
   * <p>Every purge is a set-based statement without {@code clearAutomatically}; loading those rows
   * as managed entities would abort the flush.
   *
   * @param userId user to delete
   * @throws NoSuchElementException when the user id is unknown
   * @throws BadRequestException when the user is still present in Keycloak, by the stored flag or a
   *     live check; the service account of a configured ingest gateway is exempt from the live
   *     check
   * @throws IllegalStateException when no other admin exists to receive the reassigned references
   * @throws org.springframework.web.client.RestClientException when Keycloak cannot be reached for
   *     the live check; the deletion is refused
   */
  @Transactional
  public void deleteUser(UUID userId) {
    deleteUser(userId, KeycloakPresenceCheck.ENFORCED);
  }

  /**
   * Deletes {@code userId} as {@link #deleteUser(UUID)} does, but lets a caller that removes the
   * Keycloak user itself afterwards waive the presence probe (REQ-SEC-026).
   *
   * @param userId user to delete
   * @param presenceCheck whether the Keycloak presence probe applies; {@link
   *     KeycloakPresenceCheck#ENFORCED} for every admin-facing deletion
   * @throws NoSuchElementException when the user id is unknown
   * @throws BadRequestException as {@link #deleteUser(UUID)}, except that the Keycloak probe is
   *     skipped under {@link KeycloakPresenceCheck#WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER}
   * @throws IllegalStateException as {@link #deleteUser(UUID)}
   */
  @Transactional
  public void deleteUser(UUID userId, @NotNull KeycloakPresenceCheck presenceCheck) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new NoSuchElementException("User not found"));

    if (user.isInKeycloak()) {
      throw new BadRequestException(ERROR_STILL_IN_KEYCLOAK);
    }
    boolean gatewayServiceAccount = false;
    if (presenceCheck == KeycloakPresenceCheck.ENFORCED && keycloakService.userExists(userId)) {
      if (!isConfiguredGatewayServiceAccount(userId)) {
        throw new BadRequestException(ERROR_STILL_IN_KEYCLOAK);
      }
      gatewayServiceAccount = true;
    }
    prepareErasure(userId);
    if (user.getApprovalStatus() == ApprovalStatus.PENDING) {
      eventPublisher.publishEvent(new DiscordRegistrationDecidedEvent(userId, null));
    }

    User admin =
        userRepository.findAllAdmins().stream()
            .filter(u -> !u.getId().equals(userId))
            .findFirst()
            .orElseGet(() ->
                userService
                    .getCurrentUser()
                    .filter(u -> !u.getId().equals(userId))
                    .filter(u ->
                        u.getRoles().stream()
                            .anyMatch(r -> r.getName().equalsIgnoreCase(Roles.ADMIN)))
                    .orElseThrow(
                        () -> new IllegalStateException("No admin user found to reassign data")));

    Map<Erased, Integer> erased = new EnumMap<>(Erased.class);
    for (UserErasureParticipant participant : inRunOrder()) {
      participant
          .erase(userId, admin.getId())
          .forEach((kind, rows) -> erased.merge(kind, rows, Integer::sum));
    }
    int inventoryDeleted = erased.getOrDefault(Erased.INVENTORY_ROWS, 0);
    int shipsDeleted = erased.getOrDefault(Erased.SHIPS, 0);
    int personalInventoryDeleted = erased.getOrDefault(Erased.PERSONAL_INVENTORY, 0);
    int blueprintsDeleted = erased.getOrDefault(Erased.BLUEPRINTS, 0);
    int notificationsDeleted = erased.getOrDefault(Erased.NOTIFICATIONS, 0);
    int ruleSelectorsDeleted = erased.getOrDefault(Erased.RULE_SELECTORS, 0);
    int refineryReassigned = erased.getOrDefault(Erased.REFINERY_ORDERS_REASSIGNED, 0);

    if (inventoryDeleted > 0 || shipsDeleted > 0) {
      auditRecorder.record(
          InventoryAuditEventType.INVENTORY_PURGED_ON_USER_DELETION,
          null,
          null,
          userId,
          AuditDetails.of("reason", "user-deletion")
              .with("inventoryRows", inventoryDeleted)
              .with("ships", shipsDeleted)
              .with("fromUser", userId));
    }
    if (personalInventoryDeleted > 0
        || blueprintsDeleted > 0
        || notificationsDeleted > 0
        || ruleSelectorsDeleted > 0) {
      auditRecorder.record(
          PersonalInventoryAuditEventType.PERSONAL_DATA_PURGED_ON_USER_DELETION,
          null,
          null,
          userId,
          AuditDetails.of("reason", "user-deletion")
              .with("personalInventory", personalInventoryDeleted)
              .with("blueprints", blueprintsDeleted)
              .with("notifications", notificationsDeleted)
              .with("ruleSelectors", ruleSelectorsDeleted));
    }
    if (refineryReassigned > 0) {
      auditRecorder.record(
          RefineryAuditEventType.REFINERY_ORDERS_REASSIGNED,
          null,
          null,
          userId,
          AuditDetails.of("reason", "user-deletion")
              .with("rows", refineryReassigned)
              .with("fromUser", userId)
              .with("toAdmin", admin.getId()));
    }

    userApprovalEventRepository.deleteByUserId(userId);
    userApprovalEventRepository.clearDecidedBy(userId);
    userRepository.clearApprovedBy(userId);
    if (!gatewayServiceAccount) {
      erasedAccountRegister.record(userId);
    }

    final Map<UUID, Set<UUID>> responsibleBefore =
        responsibleHolderTrackerProvider.getObject().snapshotResponsibleHoldersForUser(userId);

    auditRecorder.record(
        RoleAuditEventType.USER_DELETED,
        null,
        null,
        userId,
        AuditDetails.of("inventoryRows", inventoryDeleted)
            .with("ships", shipsDeleted)
            .with("personalInventory", personalInventoryDeleted)
            .with("blueprints", blueprintsDeleted)
            .with("notifications", notificationsDeleted)
            .with("ruleSelectors", ruleSelectorsDeleted)
            .with("refineryOrdersReassignedTo", admin.getId()));

    userRepository.delete(user);
    userRepository.flush();
    responsibleHolderTrackerProvider.getObject().recordResponsibleHolderChanges(responsibleBefore);
    log.info(
        "User {} deleted: purged {} inventory rows, {} ships, {} personal inventory, {} blueprints,"
            + " {} notifications, {} rule selectors; missions and refinery orders reassigned to"
            + " admin {}",
        userId,
        inventoryDeleted,
        shipsDeleted,
        personalInventoryDeleted,
        blueprintsDeleted,
        notificationsDeleted,
        ruleSelectorsDeleted,
        admin.getId());
  }

  /**
   * Coordinates participant locks before a caller marks the account absent in this transaction. It
   * takes the Profit hierarchy's shared lock before any participant's, so a patch change's
   * exclusive hold, which locks the same rows, is waited for at the start (REQ-PATCH-065).
   *
   * @param userId the account being deleted
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void prepareErasure(@NotNull UUID userId) {
    profitHierarchy.lockForOrderWrite();
    for (UserErasureParticipant participant : inRunOrder()) {
      if (participant instanceof PreparedUserErasureParticipant prepared) {
        prepared.prepareErasure(userId);
      }
    }
  }

  /**
   * Deletes {@code userId} for the identity module's registration flow; maps the identity-owned
   * presence mode onto {@link KeycloakPresenceCheck} and runs {@link #deleteUser(UUID,
   * KeycloakPresenceCheck)}.
   *
   * @param userId user to delete
   * @param presence whether the Keycloak presence probe applies
   * @throws NoSuchElementException as {@link #deleteUser(UUID, KeycloakPresenceCheck)}
   * @throws BadRequestException as {@link #deleteUser(UUID, KeycloakPresenceCheck)}
   * @throws IllegalStateException as {@link #deleteUser(UUID, KeycloakPresenceCheck)}
   */
  @Override
  @Transactional
  public void deleteAccount(@NotNull UUID userId, @NotNull KeycloakPresence presence) {
    deleteUser(userId, toCheck(presence));
  }

  /**
   * Maps the identity-owned presence mode onto this orchestrator's own.
   *
   * @param presence the mode the identity module passes
   * @return the matching {@link KeycloakPresenceCheck}
   */
  static @NotNull KeycloakPresenceCheck toCheck(@NotNull KeycloakPresence presence) {
    return switch (presence) {
      case ENFORCED -> KeycloakPresenceCheck.ENFORCED;
      case WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER ->
          KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER;
    };
  }

  /**
   * Returns the participants in the order they run: by phase, then by position within the phase.
   *
   * @return the participants, earliest first
   */
  public List<UserErasureParticipant> inRunOrder() {
    return erasureParticipants.stream()
        .sorted(
            Comparator.comparing(UserErasureParticipant::phase)
                .thenComparingInt(UserErasureParticipant::position))
        .toList();
  }

  /**
   * Whether this row belongs to the service account of a configured ingest gateway, the single
   * exemption from the live Keycloak presence check.
   *
   * <p>Such a row is marked missing by the roster sync yet found by id, and holds no member data.
   * Keyed on the client's service-account link as reported by Keycloak, not on the spoofable {@code
   * service-account-} username prefix.
   *
   * @param userId the row being deleted
   * @return {@code true} when Keycloak reports this user as the service account of a configured
   *     gateway client
   */
  private boolean isConfiguredGatewayServiceAccount(UUID userId) {
    Optional<String> username;
    try {
      username = keycloakService.usernameOf(userId);
    } catch (RestClientException unreachable) {
      log.warn("Could not determine whether the row is a gateway service account; refusing");
      return false;
    }
    boolean isMachine = username.filter(clientDirectory::isGatewayServiceAccount).isPresent();
    if (isMachine) {
      log.warn(
          "Deleting the stray app_user row of a configured ingest gateway's service account; "
              + "the stale in_keycloak flag is expected here because an unfiltered user listing "
              + "omits service accounts");
    }
    return isMachine;
  }
}
