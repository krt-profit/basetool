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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.RoleAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.privacy.api.events.AccountDeletionRequestDeclinedEvent;
import de.greluc.krt.profit.basetool.backend.privacy.api.events.AccountDeletionRequestResolvedEvent;
import de.greluc.krt.profit.basetool.backend.privacy.api.events.AccountDeletionRequestedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Mockito unit tests for {@link DeletionRequestService}, the members' Art. 17 erasure requests
 * (REQ-SEC-061): a request deletes nothing, is idempotent under a race, cannot be refused without a
 * reason, and on execution anonymises before deleting and reaches Keycloak only after the database
 * commit (ADR-0111).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeletionRequestServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final UUID REQUEST = UUID.randomUUID();
  private static final String HANDLE = "SomeCallsign";

  @Mock private DeletionRequestRepository deletionRequestRepository;
  @Mock private UserRepository userRepository;
  @Mock private UserDeletionService userDeletionService;
  @Mock private HandleAnonymisationService handleAnonymisationService;
  @Mock private KeycloakService keycloakService;
  @Mock private AuditService auditService;
  @Mock private AuthHelperService authHelperService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private ObjectProvider<DeletionRequestService> selfProvider;

  /** Real, not a mock: the assertions read the counter back rather than verifying a call. */
  private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

  private DeletionRequestService service;

  @BeforeEach
  void setUp() {
    service =
        new DeletionRequestService(
            deletionRequestRepository,
            userRepository,
            userDeletionService,
            handleAnonymisationService,
            keycloakService,
            auditService,
            authHelperService,
            eventPublisher,
            meterRegistry,
            selfProvider);
    when(selfProvider.getObject()).thenReturn(service);

    User user = new User();
    user.setId(USER);
    user.setUsername(HANDLE);
    when(userRepository.findById(USER)).thenReturn(Optional.of(user));
    when(deletionRequestRepository.findSubjectId(REQUEST)).thenReturn(Optional.of(USER));
    when(deletionRequestRepository.saveAndFlush(any()))
        .thenAnswer(inv -> inv.getArgument(0, DeletionRequest.class));
    when(deletionRequestRepository.save(any()))
        .thenAnswer(inv -> inv.getArgument(0, DeletionRequest.class));
    when(authHelperService.currentUserId()).thenReturn(Optional.of(UUID.randomUUID()));
  }

  private DeletionRequest pending(boolean eraseHistory) {
    DeletionRequest request = new DeletionRequest(USER, eraseHistory);
    request.setId(REQUEST);
    return request;
  }

  @Test
  void raisingARequestNeverDeletesAnything() {
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.empty());

    DeletionRequest raised = service.raise(USER, true);

    assertThat(raised.getStatus()).isEqualTo(DeletionRequestStatus.PENDING);
    assertThat(raised.isEraseHistoryRequested()).isTrue();
    verify(auditService)
        .record(
            eq(RoleAuditEventType.ACCOUNT_DELETION_REQUESTED), eq(USER), any(), eq(USER), any());
    verify(eventPublisher).publishEvent(any(AccountDeletionRequestedEvent.class));
    verifyNoInteractions(userDeletionService, keycloakService, handleAnonymisationService);
  }

  @Test
  void raisingTwiceReturnsTheExistingRequest() {
    DeletionRequest existing = pending(false);
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.of(existing));

    assertThat(service.raise(USER, true)).isSameAs(existing);

    verify(deletionRequestRepository, never()).saveAndFlush(any());
    verify(eventPublisher, never()).publishEvent(any(AccountDeletionRequestedEvent.class));
  }

  @Test
  void aConcurrentRaiseResolvesToTheWinningRow() {
    DeletionRequest winner = pending(false);
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(winner));
    when(deletionRequestRepository.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("uq_deletion_request_one_pending_per_user"));

    assertThat(service.raise(USER, false)).isSameAs(winner);
    verify(selfProvider, times(2)).getObject();
  }

  @Test
  void decidingReadsTheRequestUnderARowLock() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));

    service.execute(REQUEST, false, null);

    InOrder order = inOrder(deletionRequestRepository, userDeletionService);
    order.verify(deletionRequestRepository).findSubjectId(REQUEST);
    order.verify(userDeletionService).prepareErasure(USER);
    order.verify(deletionRequestRepository).findByIdForDecision(REQUEST);
    verify(deletionRequestRepository, never()).findById(REQUEST);
  }

  @Test
  void aStaleClientVersionIs409RatherThanADeletion() {
    DeletionRequest request = pending(false);
    ReflectionTestUtils.setField(request, "version", 7L);
    when(deletionRequestRepository.findByIdForDecision(REQUEST)).thenReturn(Optional.of(request));

    assertThatThrownBy(() -> service.execute(REQUEST, false, 6L))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(() -> service.decline(REQUEST, "a reason", 6L))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    verify(userDeletionService, never()).deleteUser(any(), any());
  }

  @Test
  void anAbsentClientVersionStillDecides() {
    DeletionRequest request = pending(false);
    ReflectionTestUtils.setField(request, "version", 7L);
    when(deletionRequestRepository.findByIdForDecision(REQUEST)).thenReturn(Optional.of(request));

    service.decline(REQUEST, "a reason", null);

    assertThat(request.getStatus()).isEqualTo(DeletionRequestStatus.DECLINED);
  }

  @Test
  void aRaceThatNeverResolvesPropagates() {
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.empty());
    when(deletionRequestRepository.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("uq_deletion_request_one_pending_per_user"));

    assertThatThrownBy(() -> service.raise(USER, false))
        .isInstanceOf(DataIntegrityViolationException.class);
    verify(deletionRequestRepository, times(3)).saveAndFlush(any());
  }

  @Test
  void withdrawingKeepsTheRowAsWithdrawn() {
    DeletionRequest request = pending(false);
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.of(request));

    Optional<DeletionRequest> withdrawn = service.withdraw(USER);

    assertThat(withdrawn).isPresent();
    assertThat(withdrawn.get().getStatus()).isEqualTo(DeletionRequestStatus.WITHDRAWN);
    verify(eventPublisher).publishEvent(any(AccountDeletionRequestResolvedEvent.class));
    assertThat(withdrawn.get().getDecidedAt()).isNotNull();
    verify(auditService)
        .record(
            eq(RoleAuditEventType.ACCOUNT_DELETION_REQUEST_WITHDRAWN),
            eq(USER),
            any(),
            eq(USER),
            any());
  }

  @Test
  void withdrawingWithoutAPendingRequestIsANoOp() {
    when(deletionRequestRepository.findByUserIdAndStatus(USER, DeletionRequestStatus.PENDING))
        .thenReturn(Optional.empty());

    assertThat(service.withdraw(USER)).isEmpty();
    verifyNoInteractions(auditService);
  }

  @Test
  void refusingWithoutAReasonIsRejected() {
    assertThatThrownBy(() -> service.decline(REQUEST, "   ", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.decline(REQUEST, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(deletionRequestRepository);
  }

  @Test
  void refusingRecordsTheReasonAndNotifiesTheMember() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));

    DeletionRequest declined =
        service.decline(REQUEST, "Offene Buchung, bitte zuerst klaeren", null);

    assertThat(declined.getStatus()).isEqualTo(DeletionRequestStatus.DECLINED);
    assertThat(declined.getDecisionNote()).isNotBlank();
    assertThat(declined.getDecidedAt()).isNotNull();
    assertThat(declined.getDecidedById()).isNotNull();
    verify(eventPublisher).publishEvent(any(AccountDeletionRequestDeclinedEvent.class));
    assertThat(new AccountDeletionRequestDeclinedEvent(USER).resolvesNotificationTypes())
        .containsExactly(NotificationType.ACCOUNT_DELETION_REQUESTED);
  }

  @Test
  void decidingAnAlreadyDecidedRequestIsRejected() {
    DeletionRequest done = pending(false);
    done.setStatus(DeletionRequestStatus.WITHDRAWN);
    when(deletionRequestRepository.findByIdForDecision(REQUEST)).thenReturn(Optional.of(done));

    assertThatThrownBy(() -> service.decline(REQUEST, "a reason", null))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void executingGrantsTheHistoryWishBeforeDeletingAndRemovesKeycloakLast() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(true)));

    service.execute(REQUEST, true, null);

    InOrder order =
        inOrder(handleAnonymisationService, userRepository, userDeletionService, keycloakService);
    order.verify(handleAnonymisationService).anonymise(eq(USER), anyList());
    order.verify(userRepository).saveAndFlush(any(User.class));
    order
        .verify(userDeletionService)
        .deleteUser(
            USER,
            UserDeletionService.KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
    order.verify(keycloakService).deleteUser(USER);
  }

  @Test
  void executingResolvesTheAdministratorsPendingNotifications() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));

    service.execute(REQUEST, false, null);

    verify(eventPublisher).publishEvent(any(AccountDeletionRequestResolvedEvent.class));
  }

  @Test
  void executingWithoutGrantingLeavesTheHandleSnapshotsAlone() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(true)));

    service.execute(REQUEST, false, null);

    verifyNoInteractions(handleAnonymisationService);
    verify(userDeletionService).deleteUser(eq(USER), any());
    verify(keycloakService).deleteUser(USER);
  }

  @Test
  void aFailingKeycloakDeleteDoesNotUndoTheLocalDeletion() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));
    Mockito.doThrow(new IllegalStateException("keycloak down"))
        .when(keycloakService)
        .deleteUser(USER);

    service.execute(REQUEST, false, null);

    verify(userDeletionService).deleteUser(eq(USER), any());
  }

  /**
   * A failing Keycloak delete after the database erasure leaves a failure counter increment and an
   * audit row with a {@code null} target and only the exception's class name.
   */
  @Test
  void aFailingKeycloakDeleteLeavesACounterAndAnAuditRow() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));
    Mockito.doThrow(new IllegalStateException("keycloak down"))
        .when(keycloakService)
        .deleteUser(USER);

    service.execute(REQUEST, false, null);

    assertEquals(
        1.0,
        meterRegistry.counter(PrivacyMetricNames.ACCOUNT_DELETION_KEYCLOAK_FAILURES).count(),
        "a swallowed Keycloak delete must bump the counter its alert reads");
    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditService)
        .record(
            eq(RoleAuditEventType.ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED),
            eq(USER),
            isNull(),
            isNull(),
            details.capture());
    String payload = details.getValue().toString();
    assertTrue(
        payload.contains("error=IllegalStateException"),
        "the payload names the failure's class: " + payload);
    assertFalse(
        payload.contains("keycloak down"),
        "the exception message never goes into the details payload: " + payload);
  }

  /** A successful Keycloak delete leaves neither the counter nor the failure row. */
  @Test
  void aSucceedingKeycloakDeleteRecordsNoFailure() {
    when(deletionRequestRepository.findByIdForDecision(REQUEST))
        .thenReturn(Optional.of(pending(false)));

    service.execute(REQUEST, false, null);

    assertEquals(
        0.0, meterRegistry.counter(PrivacyMetricNames.ACCOUNT_DELETION_KEYCLOAK_FAILURES).count());
    verify(auditService, never())
        .record(
            eq(RoleAuditEventType.ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED),
            any(),
            any(),
            any(),
            any());
  }
}
