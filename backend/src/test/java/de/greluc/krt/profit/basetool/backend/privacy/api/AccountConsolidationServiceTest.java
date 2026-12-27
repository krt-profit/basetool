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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.identity.api.AccountLinkReservation;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalDecision;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserApprovalEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.UserApprovalEventRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Unit tests for {@link AccountConsolidationService}, which folds a duplicate account into the kept
 * one (REQ-SEC-055).
 *
 * <p>Covers the step ordering, the Keycloak write sequence and the refusal guards; the row moves
 * belong to {@link UserAccountMergeService}.
 */
@ExtendWith(MockitoExtension.class)
class AccountConsolidationServiceTest {

  private static final UUID DUPLICATE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final UUID TARGET_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
  private static final UUID ADMIN_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
  private static final String SNOWFLAKE = "123456789012345678";

  @Mock private UserRepository userRepository;
  @Mock private UserAccountMergeService userAccountMergeService;
  @Mock private UserDeletionService userDeletionService;
  @Mock private UserApprovalEventRepository userApprovalEventRepository;
  @Mock private KeycloakService keycloakService;
  @Mock private ObjectProvider<AccountConsolidationService> selfProvider;

  private AccountConsolidationService service;

  @BeforeEach
  void setUp() {
    lenient().when(userRepository.tryReserveDiscordLinkAccount(any(UUID.class))).thenReturn(true);
    service =
        new AccountConsolidationService(
            userRepository,
            userAccountMergeService,
            userDeletionService,
            userApprovalEventRepository,
            keycloakService,
            new AccountLinkReservation(userRepository),
            selfProvider);
  }

  /** A duplicate carrying a Discord identity and an optimistic-lock version. */
  private User duplicate() {
    User user = new User();
    user.setId(DUPLICATE_ID);
    user.setUsername("duplicate");
    user.setVersion(0L);
    user.setDiscordGuildNickname("SquadNick");
    return user;
  }

  /** The account the member keeps. */
  private User target() {
    User user = new User();
    user.setId(TARGET_ID);
    user.setUsername("original");
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    return user;
  }

  @Test
  void consolidate_movesBelongings_thenTheIdentity_thenDisposesTheDuplicate() {
    User duplicate = duplicate();
    User target = target();
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
    when(userRepository.existsById(DUPLICATE_ID)).thenReturn(true);
    when(keycloakService.readDiscordLink(DUPLICATE_ID))
        .thenReturn(Optional.of(new KeycloakService.DiscordLink(SNOWFLAKE, "duplicate")));
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(selfProvider.getObject()).thenReturn(service);

    User result = service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID);

    InOrder order =
        inOrder(userRepository, keycloakService, userAccountMergeService, userDeletionService);
    order.verify(userRepository).tryReserveDiscordLinkAccount(DUPLICATE_ID);
    order.verify(userRepository).tryReserveDiscordLinkAccount(TARGET_ID);
    order.verify(userRepository).findById(DUPLICATE_ID);
    order.verify(keycloakService).linkDiscordIdentity(TARGET_ID, SNOWFLAKE, "duplicate");
    order.verify(userAccountMergeService).merge(DUPLICATE_ID, TARGET_ID, ADMIN_ID);
    order
        .verify(userDeletionService)
        .deleteUser(
            DUPLICATE_ID,
            UserDeletionService.KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
    order.verify(keycloakService).deleteUser(DUPLICATE_ID);

    assertFalse(duplicate.isInKeycloak());
    assertEquals(SNOWFLAKE, result.getDiscordUserId());
    assertEquals("SquadNick", result.getDiscordGuildNickname());

    ArgumentCaptor<UserApprovalEvent> audit = ArgumentCaptor.forClass(UserApprovalEvent.class);
    verify(userApprovalEventRepository).save(audit.capture());
    assertEquals(ApprovalDecision.LINKED, audit.getValue().getDecision());
    assertEquals(TARGET_ID, audit.getValue().getUserId());
  }

  /**
   * Two credential accounts for one person is a legitimate duplicate with no Discord identity at
   * all. It consolidates the same way, minus the identity move — refusing it would leave the very
   * case the member administration is the only surface for.
   */
  @Test
  void consolidate_withNoDiscordIdentity_movesBelongingsAndWritesNoLink() {
    User duplicate = duplicate();
    duplicate.setDiscordGuildNickname(null);
    User target = target();
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
    when(userRepository.existsById(DUPLICATE_ID)).thenReturn(true);
    when(keycloakService.readDiscordLink(DUPLICATE_ID)).thenReturn(Optional.empty());
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(selfProvider.getObject()).thenReturn(service);

    User result = service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID);

    verify(keycloakService, never()).linkDiscordIdentity(any(), any(), any());
    verify(userAccountMergeService).merge(DUPLICATE_ID, TARGET_ID, ADMIN_ID);
    verify(keycloakService).deleteUser(DUPLICATE_ID);
    assertNull(result.getDiscordUserId());
  }

  /**
   * The half-finished consolidation: someone linked the survivor in Keycloak before disposing of
   * the duplicate. That is precisely the state that leaves {@code discord_user_id} unwritten on the
   * survivor — the duplicate's row still holds it — so the same snowflake on both sides must be
   * treated as the ordinary case rather than a conflict.
   */
  @Test
  void consolidate_whenTheTargetAlreadyCarriesTheSameIdentity_proceeds() {
    User duplicate = duplicate();
    User target = target();
    target.setDiscordUserId(SNOWFLAKE);
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
    when(userRepository.existsById(DUPLICATE_ID)).thenReturn(true);
    when(keycloakService.readDiscordLink(DUPLICATE_ID))
        .thenReturn(Optional.of(new KeycloakService.DiscordLink(SNOWFLAKE, "duplicate")));
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(selfProvider.getObject()).thenReturn(service);

    User result = service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID);

    assertEquals(SNOWFLAKE, result.getDiscordUserId());
  }

  /**
   * A target carrying a <em>different</em> Discord identity is two identities and two accounts, not
   * one member with a duplicate. Overwriting the link would rewrite who the surviving account
   * belongs to, so the action refuses before it writes anything at all.
   */
  @Test
  void consolidate_whenTheTargetCarriesADifferentIdentity_refusesBeforeTouchingKeycloak() {
    User duplicate = duplicate();
    User target = target();
    target.setDiscordUserId("999999999999999999");
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
    when(keycloakService.readDiscordLink(DUPLICATE_ID))
        .thenReturn(Optional.of(new KeycloakService.DiscordLink(SNOWFLAKE, "duplicate")));

    BusinessConflictException refusal =
        assertThrows(
            BusinessConflictException.class,
            () -> service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID));
    assertEquals("error.account_merge.other_discord_account", refusal.getMessage());

    verify(keycloakService, never()).linkDiscordIdentity(any(), any(), any());
    verify(keycloakService, never()).deleteUser(any());
    verifyNoInteractions(userAccountMergeService, userDeletionService);
  }

  @Test
  void consolidate_intoItself_isRefused() {
    BusinessConflictException refusal =
        assertThrows(
            BusinessConflictException.class,
            () -> service.consolidate(DUPLICATE_ID, DUPLICATE_ID, 0L, ADMIN_ID));
    assertEquals("error.account_merge.same_account", refusal.getMessage());
    verifyNoInteractions(userRepository, keycloakService, userAccountMergeService);
  }

  /**
   * The purge reassigns shared aggregates to "some other admin", and an admin dissolving their own
   * account mid-operation is the one case where that fallback is reasoning about the row being
   * removed.
   */
  @Test
  void consolidate_theActingAdminsOwnAccount_isRefused() {
    User duplicate = duplicate();
    duplicate.setId(ADMIN_ID);
    when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(duplicate));

    BusinessConflictException refusal =
        assertThrows(
            BusinessConflictException.class,
            () -> service.consolidate(ADMIN_ID, TARGET_ID, 0L, ADMIN_ID));
    assertEquals("error.account_merge.own_account", refusal.getMessage());

    verifyNoInteractions(keycloakService, userAccountMergeService, userDeletionService);
  }

  @Test
  void consolidate_intoANonActiveTarget_isRefused() {
    User duplicate = duplicate();
    User target = target();
    target.setApprovalStatus(ApprovalStatus.PENDING);
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));

    BusinessConflictException refusal =
        assertThrows(
            BusinessConflictException.class,
            () -> service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID));
    assertEquals("error.account_merge.target_inactive", refusal.getMessage());

    verifyNoInteractions(keycloakService, userAccountMergeService, userDeletionService);
  }

  @Test
  void consolidate_withAStaleVersion_failsTheOptimisticLock() {
    User duplicate = duplicate();
    duplicate.setVersion(3L);
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID));

    verifyNoInteractions(keycloakService, userAccountMergeService, userDeletionService);
  }

  @Test
  void consolidate_withIncompatibleMembershipsDoesNotWriteToKeycloak() {
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate()));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target()));
    doThrow(new BusinessConflictException("Incompatible membership"))
        .when(userAccountMergeService)
        .assertMergeable(DUPLICATE_ID, TARGET_ID);

    assertThrows(
        BusinessConflictException.class,
        () -> service.consolidate(DUPLICATE_ID, TARGET_ID, null, ADMIN_ID));

    verify(keycloakService, never()).linkDiscordIdentity(any(), any(), any());
    verify(keycloakService, never()).deleteUser(any());
    verifyNoInteractions(userDeletionService);
  }

  @Test
  void failedDatabaseMergeCompensatesOnlyANewlyCreatedDiscordLink() {
    User duplicate = duplicate();
    KeycloakService.DiscordLink link = new KeycloakService.DiscordLink(SNOWFLAKE, "duplicate");
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.of(duplicate));
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target()));
    when(userRepository.existsById(DUPLICATE_ID)).thenReturn(true);
    when(keycloakService.readDiscordLink(DUPLICATE_ID)).thenReturn(Optional.of(link));
    when(keycloakService.readDiscordLink(TARGET_ID)).thenReturn(Optional.of(link));
    when(keycloakService.linkDiscordIdentity(TARGET_ID, SNOWFLAKE, "duplicate"))
        .thenReturn(true, false);
    when(selfProvider.getObject()).thenReturn(service);
    when(userAccountMergeService.merge(DUPLICATE_ID, TARGET_ID, ADMIN_ID))
        .thenThrow(new BusinessConflictException("Membership changed"));

    assertThrows(
        BusinessConflictException.class,
        () -> service.consolidate(DUPLICATE_ID, TARGET_ID, null, ADMIN_ID));
    assertThrows(
        BusinessConflictException.class,
        () -> service.consolidate(DUPLICATE_ID, TARGET_ID, null, ADMIN_ID));

    verify(keycloakService).unlinkDiscordIdentity(TARGET_ID);
    verify(keycloakService, never()).deleteUser(any());
  }

  @Test
  void consolidate_withAnUnknownDuplicate_is404() {
    when(userRepository.findById(DUPLICATE_ID)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class, () -> service.consolidate(DUPLICATE_ID, TARGET_ID, 0L, ADMIN_ID));
  }

  /**
   * When the duplicate's row is already gone, the merge and purge are skipped and the survivor is
   * only stamped.
   */
  @Test
  void completeConsolidation_whenTheDuplicateRowIsAlreadyGone_justStampsTheSurvivor() {
    User target = target();
    when(userRepository.existsById(DUPLICATE_ID)).thenReturn(false);
    when(userRepository.findById(TARGET_ID)).thenReturn(Optional.of(target));
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    User result =
        service.completeConsolidationTransactionally(
            DUPLICATE_ID, TARGET_ID, SNOWFLAKE, "SquadNick", ADMIN_ID);

    verifyNoInteractions(userAccountMergeService, userDeletionService);
    assertEquals(SNOWFLAKE, result.getDiscordUserId());
  }
}
