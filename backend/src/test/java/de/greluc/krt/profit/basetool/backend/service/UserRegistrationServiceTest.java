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

package de.greluc.krt.profit.basetool.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.identity.api.AccountErasure;
import de.greluc.krt.profit.basetool.backend.identity.api.AccountLinkReservation;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalDecision;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalRoleGrant;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakPresence;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserApprovalEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.UserApprovalEventRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRegistrationService;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.events.DiscordRegistrationDecidedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserApprovalDecidedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Mockito unit tests for {@link UserRegistrationService}: the approval lifecycle, the {@link
 * UserRegistrationService#linkRegistrationToExistingAccount} merge (REQ-SEC-026), {@link
 * UserRegistrationService#reopenRegistration} (REQ-SEC-034) and the fail-safe PENDING stamping of
 * {@link UserRegistrationService#stampNewPendingRegistration}.
 */
@ExtendWith(MockitoExtension.class)
class UserRegistrationServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private UserApprovalEventRepository userApprovalEventRepository;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private KeycloakService keycloakService;
  @Mock private AccountLinkReservation accountLinkReservation;
  @Mock private AccountErasure accountErasure;
  @Mock private ApprovalRoleGrant approvalRoleGrant;
  @Mock private ObjectProvider<UserRegistrationService> selfProvider;

  @InjectMocks private UserRegistrationService userRegistrationService;

  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID ADMIN_ID = UUID.randomUUID();
  private static final UUID TARGET_ID = UUID.randomUUID();
  private static final String SNOWFLAKE = "123456789012345678";

  private static User pendingUser(long version) {
    User u = new User();
    u.setId(USER_ID);
    u.setApprovalStatus(ApprovalStatus.PENDING);
    u.setVersion(version);
    return u;
  }

  private static User activeTarget() {
    User u = new User();
    u.setId(TARGET_ID);
    u.setApprovalStatus(ApprovalStatus.ACTIVE);
    u.setDisplayName("ExamplePilot");
    u.setVersion(0L);
    return u;
  }

  private static Role roleWithCode(String code) {
    Role r = new Role();
    r.setName(code);
    r.setCode(code);
    return r;
  }

  @Test
  void approveUser_setsActive_stampsAdmin_andAuditsApproved() {
    User user = pendingUser(3L);
    user.setEmail("pilot@example.test");
    user.setDisplayName("Maverick");
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
    when(userRepository.saveAndFlush(user)).thenReturn(user);

    User result = userRegistrationService.approveUser(USER_ID, 3L, ADMIN_ID);

    assertEquals(ApprovalStatus.ACTIVE, result.getApprovalStatus());
    assertEquals(ADMIN_ID, result.getApprovedById());
    assertNotNull(result.getApprovedAt());
    ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
    verify(userApprovalEventRepository).save(audit.capture());
    assertEquals(ApprovalDecision.APPROVED, audit.getValue().getDecision());
    assertEquals(USER_ID, audit.getValue().getUserId());
    assertEquals(ADMIN_ID, audit.getValue().getDecidedById());
    ArgumentCaptor<UserApprovalDecidedEvent> mail =
        ArgumentCaptor.forClass(UserApprovalDecidedEvent.class);
    verify(eventPublisher).publishEvent(mail.capture());
    assertTrue(mail.getValue().approved());
    assertEquals(USER_ID, mail.getValue().userId());
    assertEquals("pilot@example.test", mail.getValue().recipientEmail());
    assertEquals("Maverick", mail.getValue().recipientName());
    assertNull(mail.getValue().reason());
    verify(eventPublisher).publishEvent(new DiscordRegistrationDecidedEvent(USER_ID, ADMIN_ID));
  }

  /**
   * Approving a registration grants KRT Member, recorded as the approving admin's (REQ-SEC-088).
   */
  @Test
  void approveUser_grantsKrtMemberAsTheApprovingAdmin() {
    User user = pendingUser(3L);
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
    when(userRepository.saveAndFlush(user)).thenReturn(user);

    userRegistrationService.approveUser(USER_ID, 3L, ADMIN_ID);

    verify(approvalRoleGrant).grantOnApproval(user, ADMIN_ID);
  }

  /** Rejecting a registration grants no role. */
  @Test
  void rejectUser_grantsNoRole() {
    User user = pendingUser(0L);
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
    when(userRepository.saveAndFlush(user)).thenReturn(user);

    userRegistrationService.rejectUser(USER_ID, null, 0L, ADMIN_ID);

    verifyNoInteractions(approvalRoleGrant);
  }

  @Test
  void rejectUser_setsRejected_andAuditsReason() {
    User user = pendingUser(0L);
    user.setEmail("reject@example.test");
    user.setDisplayName("Goose");
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
    when(userRepository.saveAndFlush(user)).thenReturn(user);

    User result = userRegistrationService.rejectUser(USER_ID, "not a real member", 0L, ADMIN_ID);

    assertEquals(ApprovalStatus.REJECTED, result.getApprovalStatus());
    ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
    verify(userApprovalEventRepository).save(audit.capture());
    assertEquals(ApprovalDecision.REJECTED, audit.getValue().getDecision());
    assertEquals("not a real member", audit.getValue().getReason());
    ArgumentCaptor<UserApprovalDecidedEvent> mail =
        ArgumentCaptor.forClass(UserApprovalDecidedEvent.class);
    verify(eventPublisher).publishEvent(mail.capture());
    assertFalse(mail.getValue().approved());
    assertEquals("reject@example.test", mail.getValue().recipientEmail());
    assertEquals("not a real member", mail.getValue().reason());
    verify(eventPublisher).publishEvent(new DiscordRegistrationDecidedEvent(USER_ID, ADMIN_ID));
  }

  @Test
  void approveUser_staleVersion_throws409_andWritesNoAudit() {
    User user = pendingUser(5L);
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> userRegistrationService.approveUser(USER_ID, 3L, ADMIN_ID));

    verify(userApprovalEventRepository, never()).save(any());
    verify(eventPublisher, never()).publishEvent(any());
    verifyNoInteractions(approvalRoleGrant);
    assertEquals(ApprovalStatus.PENDING, user.getApprovalStatus());
  }

  @Test
  void decide_onNonPendingUser_throwsConflict_andWritesNoAudit() {
    User active = pendingUser(2L);
    active.setApprovalStatus(ApprovalStatus.ACTIVE);
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(active));

    BusinessConflictException refusal =
        assertThrows(
            BusinessConflictException.class,
            () -> userRegistrationService.rejectUser(USER_ID, "oops", 2L, ADMIN_ID));
    assertEquals("error.registration.already_decided", refusal.getMessage());

    verify(userApprovalEventRepository, never()).save(any());
    verify(eventPublisher, never()).publishEvent(any());
    assertEquals(ApprovalStatus.ACTIVE, active.getApprovalStatus());
  }

  /**
   * Tests for {@link UserRegistrationService#stampNewPendingRegistration}, the shared fail-safe
   * PENDING stamping applied by both Keycloak reconciliation sync paths.
   */
  @Nested
  class StampNewPendingRegistrationTests {

    @Test
    void stampsPending_andReturnsTrue_forBrandNewNonAdmin() {
      User user = new User();

      boolean stamped = userRegistrationService.stampNewPendingRegistration(user, true);

      assertTrue(stamped);
      assertEquals(ApprovalStatus.PENDING, user.getApprovalStatus());
    }

    @Test
    void doesNotStamp_forBrandNewAdmin() {
      User user = new User();
      user.setRoles(new java.util.HashSet<>(Set.of(roleWithCode("ADMIN"))));
      ApprovalStatus before = user.getApprovalStatus();

      boolean stamped = userRegistrationService.stampNewPendingRegistration(user, true);

      assertFalse(stamped);
      assertEquals(before, user.getApprovalStatus(), "an admin keeps the entity-default status");
    }

    @Test
    void doesNotStamp_forExistingUser() {
      User user = new User();
      ApprovalStatus before = user.getApprovalStatus();

      boolean stamped = userRegistrationService.stampNewPendingRegistration(user, false);

      assertFalse(stamped);
      assertEquals(before, user.getApprovalStatus());
    }

    @Test
    void doesNotStamp_whenApprovalGateDisabled() {
      ReflectionTestUtils.setField(userRegistrationService, "requireApproval", false);
      User user = new User();
      ApprovalStatus before = user.getApprovalStatus();

      boolean stamped = userRegistrationService.stampNewPendingRegistration(user, true);

      assertFalse(stamped);
      assertEquals(before, user.getApprovalStatus());
    }
  }

  /**
   * Tests for {@link UserRegistrationService#linkRegistrationToExistingAccount} — the admin-driven
   * merge of a pending Discord registration onto an existing account (REQ-SEC-026).
   */
  @Nested
  class LinkRegistrationTests {

    @Test
    void linkRegistration_movesIdentity_deletesDuplicate_setsFieldsAndAuditsLinked() {
      User pending = pendingUser(0L);
      pending.setDiscordGuildNickname("ExamplePilot");
      User target = activeTarget();
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));
      when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
      when(keycloakService.readDiscordLink(USER_ID))
          .thenReturn(Optional.of(new KeycloakService.DiscordLink(SNOWFLAKE, "examplehandle4711")));
      when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
      when(selfProvider.getObject()).thenReturn(userRegistrationService);

      User result =
          userRegistrationService.linkRegistrationToExistingAccount(
              USER_ID, TARGET_ID, 0L, ADMIN_ID);

      InOrder order = inOrder(keycloakService, accountErasure);
      order.verify(keycloakService).unlinkDiscordIdentity(USER_ID);
      order.verify(keycloakService).linkDiscordIdentity(TARGET_ID, SNOWFLAKE, "examplehandle4711");
      order
          .verify(accountErasure)
          .deleteAccount(USER_ID, KeycloakPresence.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
      order.verify(keycloakService).deleteUser(USER_ID);
      assertFalse(pending.isInKeycloak());
      assertEquals(SNOWFLAKE, result.getDiscordUserId());
      assertEquals("ExamplePilot", result.getDiscordGuildNickname());
      ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
      verify(userApprovalEventRepository).save(audit.capture());
      assertEquals(ApprovalDecision.LINKED, audit.getValue().getDecision());
      assertEquals(TARGET_ID, audit.getValue().getUserId());
      assertEquals(ADMIN_ID, audit.getValue().getDecidedById());
    }

    @Test
    void linkRegistration_recoversViaLocalDiscordId_whenKeycloakUserAlreadyGone() {
      User pending = pendingUser(0L);
      pending.setUsername("examplehandle4711");
      pending.setDiscordUserId(SNOWFLAKE);
      User target = activeTarget();
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));
      when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
      when(keycloakService.readDiscordLink(USER_ID)).thenReturn(Optional.empty());
      when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
      when(selfProvider.getObject()).thenReturn(userRegistrationService);

      User result =
          userRegistrationService.linkRegistrationToExistingAccount(
              USER_ID, TARGET_ID, 0L, ADMIN_ID);

      verify(keycloakService).linkDiscordIdentity(TARGET_ID, SNOWFLAKE, "examplehandle4711");
      verify(keycloakService).deleteUser(USER_ID);
      verify(accountErasure)
          .deleteAccount(USER_ID, KeycloakPresence.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
      assertEquals(SNOWFLAKE, result.getDiscordUserId());
      ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
      verify(userApprovalEventRepository).save(audit.capture());
      assertEquals(ApprovalDecision.LINKED, audit.getValue().getDecision());
    }

    @Test
    void linkRegistration_refusesAReservedAccountBeforeTouchingKeycloak() {
      doThrow(new BusinessConflictException("error.account_merge.already_running"))
          .when(accountLinkReservation)
          .reserve(USER_ID, TARGET_ID);

      assertLinkRefused(TARGET_ID, "error.account_merge.already_running");

      verifyNoInteractions(
          userRepository, keycloakService, accountErasure, userApprovalEventRepository);
    }

    @Test
    void linkRegistration_staleVersion_throws409_andTouchesNothing() {
      User pending = pendingUser(5L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));

      assertThrows(
          ObjectOptimisticLockingFailureException.class,
          () ->
              userRegistrationService.linkRegistrationToExistingAccount(
                  USER_ID, TARGET_ID, 3L, ADMIN_ID));

      verifyNoInteractions(keycloakService);
      verify(userApprovalEventRepository, never()).save(any());
    }

    @Test
    void linkRegistration_targetAlreadyDiscordLinked_throwsConflict_andWritesNothing() {
      User pending = pendingUser(0L);
      User target = activeTarget();
      target.setDiscordUserId("999999999999999999");
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));
      when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));

      assertLinkRefused(TARGET_ID, "error.account_merge.target_has_discord");

      verifyNoInteractions(keycloakService);
      verify(userApprovalEventRepository, never()).save(any());
    }

    @Test
    void linkRegistration_pendingHasNoDiscordIdentity_throwsConflict_andDoesNotWrite() {
      User pending = pendingUser(0L);
      User target = activeTarget();
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));
      when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
      when(keycloakService.readDiscordLink(USER_ID)).thenReturn(Optional.empty());

      assertLinkRefused(TARGET_ID, "error.account_merge.no_discord_identity");

      verify(keycloakService, never()).linkDiscordIdentity(any(), any(), any());
      verify(keycloakService, never()).deleteUser(any());
    }

    @Test
    void linkRegistration_targetNotActive_throwsConflict() {
      User pending = pendingUser(0L);
      User target = activeTarget();
      target.setApprovalStatus(ApprovalStatus.PENDING);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));
      when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));

      assertLinkRefused(TARGET_ID, "error.account_merge.target_inactive");

      verifyNoInteractions(keycloakService);
    }

    @Test
    void linkRegistration_toItself_throwsConflict() {
      User pending = pendingUser(0L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));

      assertLinkRefused(USER_ID, "error.account_merge.same_account");

      verifyNoInteractions(keycloakService);
    }

    @Test
    void linkRegistration_alreadyDecided_throwsConflict() {
      User decided = pendingUser(0L);
      decided.setApprovalStatus(ApprovalStatus.REJECTED);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(decided));

      assertLinkRefused(TARGET_ID, "error.account_merge.registration_not_pending");

      verifyNoInteractions(keycloakService);
    }

    private void assertLinkRefused(UUID targetId, String messageKey) {
      BusinessConflictException refusal =
          assertThrows(
              BusinessConflictException.class,
              () ->
                  userRegistrationService.linkRegistrationToExistingAccount(
                      USER_ID, targetId, 0L, ADMIN_ID));
      assertEquals(messageKey, refusal.getMessage());
    }
  }

  /**
   * Tests for the reversal of an erroneous rejection (REQ-SEC-034): {@link
   * UserRegistrationService#findRejectedRegistrations()} makes a rejected row findable and {@link
   * UserRegistrationService#reopenRegistration} returns it to the approval queue as PENDING.
   */
  @Nested
  class ReopenRegistrationTests {

    private static User rejectedUser(long version) {
      User u = new User();
      u.setId(USER_ID);
      u.setApprovalStatus(ApprovalStatus.REJECTED);
      u.setApprovedAt(Instant.parse("2026-06-29T10:15:00Z"));
      u.setApprovedById(UUID.randomUUID());
      u.setVersion(version);
      return u;
    }

    @Test
    void reopenRegistration_setsPending_clearsDecisionStamp_andAuditsReopened() {
      User user = rejectedUser(7L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.saveAndFlush(user)).thenReturn(user);

      User result =
          userRegistrationService.reopenRegistration(USER_ID, "rejected by mistake", 7L, ADMIN_ID);

      assertEquals(ApprovalStatus.PENDING, result.getApprovalStatus());
      assertNull(result.getApprovedAt());
      assertNull(result.getApprovedById());
      ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
      verify(userApprovalEventRepository).save(audit.capture());
      assertEquals(ApprovalDecision.REOPENED, audit.getValue().getDecision());
      assertEquals(USER_ID, audit.getValue().getUserId());
      assertEquals(ADMIN_ID, audit.getValue().getDecidedById());
      assertEquals("rejected by mistake", audit.getValue().getReason());
    }

    @Test
    void reopenRegistration_publishesNoNotification() {
      User user = rejectedUser(0L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.saveAndFlush(user)).thenReturn(user);

      userRegistrationService.reopenRegistration(USER_ID, null, 0L, ADMIN_ID);

      verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void reopenRegistration_onPendingUser_throwsConflict_andWritesNoAudit() {
      User pending = pendingUser(1L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(pending));

      BusinessConflictException refusal =
          assertThrows(
              BusinessConflictException.class,
              () -> userRegistrationService.reopenRegistration(USER_ID, null, 1L, ADMIN_ID));
      assertEquals("error.registration.not_rejected", refusal.getMessage());

      verify(userApprovalEventRepository, never()).save(any());
      verify(userRepository, never()).saveAndFlush(any());
      assertEquals(ApprovalStatus.PENDING, pending.getApprovalStatus());
    }

    @Test
    void reopenRegistration_onActiveUser_throwsConflict_andLeavesAccessIntact() {
      User active = pendingUser(2L);
      active.setApprovalStatus(ApprovalStatus.ACTIVE);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(active));

      BusinessConflictException refusal =
          assertThrows(
              BusinessConflictException.class,
              () -> userRegistrationService.reopenRegistration(USER_ID, null, 2L, ADMIN_ID));
      assertEquals("error.registration.not_rejected", refusal.getMessage());

      verify(userApprovalEventRepository, never()).save(any());
      verify(userRepository, never()).saveAndFlush(any());
      assertEquals(ApprovalStatus.ACTIVE, active.getApprovalStatus());
    }

    @Test
    void reopenRegistration_staleVersion_throws409_andWritesNoAudit() {
      User user = rejectedUser(5L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

      assertThrows(
          ObjectOptimisticLockingFailureException.class,
          () -> userRegistrationService.reopenRegistration(USER_ID, null, 3L, ADMIN_ID));

      verify(userApprovalEventRepository, never()).save(any());
      assertEquals(ApprovalStatus.REJECTED, user.getApprovalStatus());
    }

    @Test
    void reopenRegistration_unknownUser_throwsNotFound() {
      when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

      assertThrows(
          NotFoundException.class,
          () -> userRegistrationService.reopenRegistration(USER_ID, null, null, ADMIN_ID));

      verify(userApprovalEventRepository, never()).save(any());
    }

    @Test
    void rejectedRegistration_canBeReopenedAndThenApproved() {
      User user = rejectedUser(4L);
      when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
      when(userRepository.saveAndFlush(user)).thenReturn(user);

      User reopened = userRegistrationService.reopenRegistration(USER_ID, null, 4L, ADMIN_ID);
      assertEquals(ApprovalStatus.PENDING, reopened.getApprovalStatus());

      User approved = userRegistrationService.approveUser(USER_ID, 4L, ADMIN_ID);
      assertEquals(ApprovalStatus.ACTIVE, approved.getApprovalStatus());
      assertEquals(ADMIN_ID, approved.getApprovedById());
      assertNotNull(approved.getApprovedAt());

      ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
      verify(userApprovalEventRepository, times(2)).save(audit.capture());
      assertEquals(ApprovalDecision.REOPENED, audit.getAllValues().get(0).getDecision());
      assertEquals(ApprovalDecision.APPROVED, audit.getAllValues().get(1).getDecision());
    }

    @Test
    void findRejectedRegistrations_readsTheRejectedRows() {
      User rejected = rejectedUser(0L);
      when(userRepository.findByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.REJECTED))
          .thenReturn(List.of(rejected));

      assertEquals(List.of(rejected), userRegistrationService.findRejectedRegistrations());
    }
  }
}
