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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.bank.api.BankRequestApprover;
import de.greluc.krt.profit.basetool.backend.bank.api.events.BankAccountResponsibleAssignedEvent;
import de.greluc.krt.profit.basetool.backend.bank.api.events.BankBookingRequestNoticesReconciledEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RolesChangedObserver;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.notification.api.RoleRecipientDirectory;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Bereich;
import de.greluc.krt.profit.basetool.backend.orgunit.api.BereichRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Department;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ResponsibleHolderTracker;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the responsible holders (Kontoverantwortliche) of bank accounts from persisted
 * membership ranks, and audits changes to them around leadership mutations (REQ-BANK-034,
 * ADR-0070).
 *
 * <p>It carries no caller context and depends on no scope-kernel bean, so the interactive
 * org-unit/bank authorization stays in {@link OrgUnitBankAccessService} (ADR-0020) and the bank
 * classes stay org-unit-blind (REQ-BANK-008).
 */
@Service
@RequiredArgsConstructor
public class OrgUnitBankResponsibilityService
    implements ResponsibleHolderTracker, RolesChangedObserver {

  private final BankAccountRepository bankAccountRepository;
  private final OrgUnitMembershipRepository orgUnitMembershipRepository;
  private final BereichRepository bereichRepository;
  private final BankAuditService bankAuditService;
  private final BankBookingRequestRepository bankBookingRequestRepository;
  private final AuthHelperService authHelperService;
  private final ApplicationEventPublisher eventPublisher;
  private final RoleRecipientDirectory roleRecipientDirectory;

  /**
   * Rechecks open booking requests when a responsible holder's seat eligibility changes.
   *
   * @param userId the member whose roles were reconciled
   * @param roles the resulting roles
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void onRolesChanged(@NotNull UUID userId, @NotNull Set<Role> roles) {
    Set<UUID> affected = new LinkedHashSet<>();
    orgUnitMembershipRepository
        .findAllOnActiveOrgUnitsByIdUserId(userId)
        .forEach(seat -> {
          switch (seat.getRole()) {
            case STAFFELLEITER, SK_LEAD, BEREICHSLEITER ->
                affected.addAll(responsibleAuditAccountIds(seat.getId().getOrgUnitId()));
            case OL_MEMBER ->
                bankAccountRepository
                    .findFirstByType(BankAccountType.CARTEL)
                    .ifPresent(account -> affected.add(account.getId()));
            default -> {}
          }
        });
    if (affected.isEmpty()) {
      return;
    }
    Set<UUID> recipients = new LinkedHashSet<>(roleRecipientDirectory.holdersOfRole(Roles.ADMIN));
    recipients.add(userId);
    for (BankAccount account : bankAccountRepository.findAllById(affected)) {
      reconcileRequests(account, openRequests(account.getId()), recipients);
    }
  }

  /**
   * Resolves the seat holders responsible for an account (REQ-BANK-034) from the stored seats,
   * whether their unit is active or not, unfiltered by role: the audit diff of a holder change and
   * the hand-over read it as is. A notice reads {@link #resolveNotifiedResponsibleHolderUserIds}.
   *
   * <p>Staffelkonto: its {@code STAFFELLEITER}; SK-Konto: its {@code SK_LEAD}; Bereichskonto: its
   * {@code BEREICHSLEITER}; {@code CARTEL}: every {@code OL_MEMBER}; {@code CARTEL_BANK}: the
   * {@code BEREICHSLEITER} of every {@code Department.PROFIT} Bereich; Sonderkonto: none.
   *
   * @param accountId the account whose responsible holders to resolve
   * @return the responsible holders' user ids; never {@code null}, empty for a Sonderkonto, an
   *     unlinked account or a missing account
   */
  @NotNull
  @Transactional(readOnly = true)
  public Set<UUID> resolveResponsibleHolderUserIds(@NotNull UUID accountId) {
    return bankAccountRepository
        .findById(accountId)
        .map(account -> responsibleHolders(account, false))
        .orElse(Set.of());
  }

  /**
   * Resolves the responsible holders a notice about an account addresses: those of {@link
   * #resolveResponsibleHolderUserIds} whose seat is on an active unit, so the account of a
   * deactivated unit notifies none of its seat holders (REQ-BANK-034, REQ-ORG-032). The
   * notification directory then keeps only those holding {@code KRT Member} (REQ-NOTIF-024).
   *
   * @param accountId the account whose notified holders to resolve
   * @return the notified holders' user ids; never {@code null}, empty for a deactivated owning
   *     unit, a Sonderkonto, an unlinked account or a missing account
   */
  @NotNull
  @Transactional(readOnly = true)
  public Set<UUID> resolveNotifiedResponsibleHolderUserIds(@NotNull UUID accountId) {
    return bankAccountRepository
        .findById(accountId)
        .map(account -> responsibleHolders(account, true))
        .orElse(Set.of());
  }

  /**
   * Resolves the responsible holders of an account by its type.
   *
   * @param account the account
   * @param activeUnitsOnly whether only seats on active units count
   * @return the responsible holders' user ids; never {@code null}, possibly empty
   */
  @NotNull
  private Set<UUID> responsibleHolders(@NotNull BankAccount account, boolean activeUnitsOnly) {
    if (account.getType() == BankAccountType.CARTEL_BANK) {
      return resolveCartelBankResponsibleHolders(activeUnitsOnly);
    }
    OrgUnit owner = account.getOrgUnit();
    if (owner == null || (activeUnitsOnly && !owner.isActive())) {
      return Set.of();
    }
    return switch (account.getType()) {
      case ORG_UNIT ->
          orgUnitMembershipRepository.findUserIdsByOrgUnitAndRole(
              owner.getId(),
              owner.getKind() == OrgUnitKind.SPECIAL_COMMAND
                  ? MembershipRole.SK_LEAD
                  : MembershipRole.STAFFELLEITER);
      case AREA ->
          orgUnitMembershipRepository.findUserIdsByOrgUnitAndRole(
              owner.getId(), MembershipRole.BEREICHSLEITER);
      case CARTEL ->
          orgUnitMembershipRepository.findUserIdsByOrgUnitAndRole(
              owner.getId(), MembershipRole.OL_MEMBER);
      case CARTEL_BANK, SPECIAL -> Set.of();
    };
  }

  /**
   * Resolves the responsible holders of the {@code CARTEL_BANK} account (REQ-BANK-034): the {@code
   * BEREICHSLEITER} of every {@code Department.PROFIT} Bereich, unioned. The reverse of {@code
   * OrgUnitBankAccessService#isProfitBereichsleiter}.
   *
   * @param activeUnitsOnly whether only the active Profit Bereiche count
   * @return the Profit-Bereichsleiter user ids; never {@code null}, possibly empty
   */
  @NotNull
  private Set<UUID> resolveCartelBankResponsibleHolders(boolean activeUnitsOnly) {
    List<UUID> profitBereichIds =
        bereichRepository.findByDepartment(Department.PROFIT).stream()
            .filter(bereich -> !activeUnitsOnly || bereich.isActive())
            .map(Bereich::getId)
            .toList();
    if (profitBereichIds.isEmpty()) {
      return new LinkedHashSet<>();
    }
    return new LinkedHashSet<>(
        orgUnitMembershipRepository.findUserIdsByOrgUnitIdsAndRole(
            profitBereichIds, MembershipRole.BEREICHSLEITER));
  }

  /**
   * Snapshots the current responsible-holder sets of every account whose holders depend on the org
   * unit's leadership, as the "before" side for {@link #recordResponsibleHolderChanges(Map)}.
   *
   * <p>Covers the account the org unit owns and, for a {@code Department.PROFIT} Bereich, the
   * accounts whose responsible sets include the Profit-Bereichsleiter.
   *
   * @param orgUnitId the org unit whose leadership is about to change
   * @return the affected accounts mapped to their current responsible-holder user ids; empty when
   *     the org unit owns no account and is not a Profit Bereich
   */
  @NotNull
  @Transactional
  @Override
  public Map<UUID, Set<UUID>> snapshotResponsibleHolders(@NotNull UUID orgUnitId) {
    Map<UUID, Set<UUID>> snapshot = new HashMap<>();
    for (UUID accountId : responsibleAuditAccountIds(orgUnitId)) {
      snapshot.put(accountId, resolveResponsibleHolderUserIds(accountId));
    }
    return snapshot;
  }

  /**
   * Snapshots the responsible holders of every account tied to any org unit the user belongs to, as
   * the "before" side of removing the user from all of them (REQ-BANK-034).
   *
   * <p>Resolves the org units through {@link
   * OrgUnitMembershipRepository#findOrgUnitIdsByUserId(UUID)} without loading membership entities,
   * because it runs inside the user-deletion transaction; delegates to {@link
   * #snapshotResponsibleHolders(UUID)} per org unit.
   *
   * @param userId the user about to be removed from all their org units
   * @return the affected accounts mapped to their current responsible-holder user ids
   */
  @NotNull
  @Transactional
  @Override
  public Map<UUID, Set<UUID>> snapshotResponsibleHoldersForUser(@NotNull UUID userId) {
    Set<UUID> orgUnitIds =
        new LinkedHashSet<>(orgUnitMembershipRepository.findOrgUnitIdsByUserId(userId));
    Map<UUID, Set<UUID>> snapshot = new HashMap<>();
    for (UUID orgUnitId : orgUnitIds) {
      snapshot.putAll(snapshotResponsibleHolders(orgUnitId));
    }
    return snapshot;
  }

  /**
   * Records one {@code ACCOUNT_RESPONSIBLE_CHANGED} bank audit event (REQ-BANK-034) for every
   * account whose responsible-holder set differs from the {@code before} snapshot, and hands the
   * account's open requests over to the new holders.
   *
   * <p>Runs in the mutation's transaction; {@link BankAuditService} captures the actor. {@code
   * targetUserId} is the sole new holder for a singleton set, else {@code null}. Every new holder
   * is told how many requests await their approval, and every open request's notice moves from the
   * former to the new holders (REQ-NOTIF-023).
   *
   * @param before the pre-mutation snapshot from {@link #snapshotResponsibleHolders(UUID)}
   */
  @Transactional
  @Override
  public void recordResponsibleHolderChanges(@NotNull Map<UUID, Set<UUID>> before) {
    before.forEach((accountId, oldHolders) -> {
      Set<UUID> newHolders = resolveResponsibleHolderUserIds(accountId);
      if (!oldHolders.equals(newHolders)) {
        bankAuditService.record(
            BankAuditEventType.ACCOUNT_RESPONSIBLE_CHANGED,
            accountId,
            null,
            newHolders.size() == 1 ? newHolders.iterator().next() : null,
            AuditDetails.of("old", joinResponsibleIds(oldHolders))
                .with("new", joinResponsibleIds(newHolders)));
        announceResponsibleHolderChange(accountId, oldHolders, newHolders);
      }
    });
  }

  /**
   * Tells every member who became responsible for the account, and reconciles the notices of the
   * account's open requests for everyone who became or stopped being responsible (REQ-BANK-034,
   * REQ-NOTIF-023).
   *
   * @param accountId the account whose holders changed
   * @param oldHolders the holders before the change
   * @param newHolders the holders after it
   */
  private void announceResponsibleHolderChange(
      @NotNull UUID accountId, @NotNull Set<UUID> oldHolders, @NotNull Set<UUID> newHolders) {
    BankAccount account = bankAccountRepository.findById(accountId).orElse(null);
    if (account == null) {
      return;
    }
    Set<UUID> added = new LinkedHashSet<>(newHolders);
    added.removeAll(oldHolders);
    Set<UUID> changed = new LinkedHashSet<>(added);
    oldHolders.stream().filter(holder -> !newHolders.contains(holder)).forEach(changed::add);

    List<BankBookingRequest> open = openRequests(accountId);
    int awaitingHolder =
        (int)
            open.stream()
                .filter(BankBookingRequest::isRequiresOwnerApproval)
                .filter(request -> !request.isOwnerApprovalGranted())
                .filter(request ->
                    request.getRequiredApprover() == BankRequestApprover.RESPONSIBLE_HOLDER)
                .count();
    UUID actor = authHelperService.currentUserId().orElse(null);
    for (UUID holder : added) {
      eventPublisher.publishEvent(
          new BankAccountResponsibleAssignedEvent(
              accountId, holder, account.getAccountNo(), awaitingHolder, actor));
    }
    changed.addAll(roleRecipientDirectory.holdersOfRole(Roles.ADMIN));
    reconcileRequests(account, open, changed);
  }

  private List<BankBookingRequest> openRequests(UUID accountId) {
    return bankBookingRequestRepository.findByAccountIdAndStatusOrderByCreatedAtAsc(
        accountId, BankBookingRequestStatus.PENDING);
  }

  private void reconcileRequests(
      BankAccount account, List<BankBookingRequest> requests, Set<UUID> recipients) {
    OrgUnit orgUnit = account.getOrgUnit();
    String shorthand = orgUnit == null ? null : orgUnit.getShorthand();
    for (BankBookingRequest request : requests) {
      eventPublisher.publishEvent(
          new BankBookingRequestNoticesReconciledEvent(
              request.getId(),
              account.getId(),
              request.getType(),
              request.getAmount(),
              account.getAccountNo(),
              request.getRequesterHandle(),
              shorthand,
              request.getRequestedBy(),
              recipients));
    }
  }

  /**
   * Returns the bank accounts whose responsible holders can change with the org unit's leadership:
   * the account it owns plus, for a {@code Department.PROFIT} Bereich, the {@code CARTEL_BANK}
   * account.
   *
   * @param orgUnitId the org unit whose leadership changes
   * @return the affected account ids; never {@code null}, possibly empty
   */
  @NotNull
  private Set<UUID> responsibleAuditAccountIds(@NotNull UUID orgUnitId) {
    Set<UUID> ids = new LinkedHashSet<>();
    bankAccountRepository.findByOrgUnitId(orgUnitId).ifPresent(account -> ids.add(account.getId()));
    if (isProfitBereich(orgUnitId)) {
      bankAccountRepository
          .findFirstByType(BankAccountType.CARTEL_BANK)
          .ifPresent(account -> ids.add(account.getId()));
    }
    return ids;
  }

  /**
   * {@code true} iff the org unit is a {@code Department.PROFIT} Bereich — whose Bereichsleiter is
   * the responsible holder of the {@code CARTEL_BANK} account (REQ-BANK-034), so its leadership
   * change ripples onto that account.
   *
   * @param orgUnitId the org unit to test
   * @return {@code true} for a Profit Bereich
   */
  private boolean isProfitBereich(@NotNull UUID orgUnitId) {
    return bereichRepository.findByDepartment(Department.PROFIT).stream()
        .anyMatch(bereich -> bereich.getId().equals(orgUnitId));
  }

  /**
   * Joins a responsible-holder user-id set into a stable, comma-separated audit-detail value:
   * sorted for a deterministic payload and free of whitespace, so it is a legal {@link
   * AuditDetails} value.
   *
   * @param ids the user ids
   * @return the sorted comma-joined ids, or an empty string for an empty set
   */
  @NotNull
  private static String joinResponsibleIds(@NotNull Set<UUID> ids) {
    return ids.stream().map(UUID::toString).sorted().collect(Collectors.joining(","));
  }
}
