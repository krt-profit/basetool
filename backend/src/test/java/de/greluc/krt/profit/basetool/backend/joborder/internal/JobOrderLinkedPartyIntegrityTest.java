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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

import de.greluc.krt.profit.basetool.backend.admin.api.TransferFeePolicy.RateSnapshot;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort.Counterparty;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection.Type;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Checks the order parties of Bank attempts in the holder-based forms ADR-0438 retired against the
 * current order before the Bank confirms or replaces them: each form passes while its custodians,
 * payee and designation are current and turns stale once one of them changed (REQ-ORDERS-075).
 */
@ExtendWith(MockitoExtension.class)
class JobOrderLinkedPartyIntegrityTest {
  private static final BigDecimal AMOUNT = new BigDecimal("300000");
  private static final RateSnapshot RATE = new RateSnapshot(new BigDecimal("0.005"));
  private static final String BENEFICIARY = "Accountless beneficiary";

  @Mock private JobOrderLinkedMoneyCommands commands;
  @Mock private JobOrderMoneyHolderRepository holderRepository;
  @Mock private JobOrderMoneyRecipients recipients;
  @Mock private JobOrderBankPort port;

  private final Map<UUID, UUID> custodians = new HashMap<>();
  private final Map<UUID, JobOrderMoneyHolder> holders = new HashMap<>();
  private final Map<UUID, JobOrderMoneyRecipient> designations = new HashMap<>();
  private final Map<JobOrderMoneyRecipient, JobOrderMoneyRecipients.Party> parties =
      new IdentityHashMap<>();
  private final UUID orderId = UUID.randomUUID();
  private final UUID account = UUID.randomUUID();
  private final UUID source = UUID.randomUUID();
  private final UUID destination = UUID.randomUUID();
  private final UUID person = UUID.randomUUID();
  private final UUID designatedAccount = UUID.randomUUID();
  private final UUID sourceUser = UUID.randomUUID();
  private final UUID destinationUser = UUID.randomUUID();
  private final UUID personUser = UUID.randomUUID();
  private final UUID sourceCustodian = UUID.randomUUID();
  private final UUID destinationCustodian = UUID.randomUUID();
  private final UUID personCustodian = UUID.randomUUID();

  private JobOrderLinkedPartyIntegrity integrity;
  private JobOrder order;

  @BeforeEach
  void setUp() {
    integrity = new JobOrderLinkedPartyIntegrity(commands, holderRepository, recipients);
    order = new JobOrder();
    order.setId(orderId);
    lenient().when(commands.port()).thenReturn(port);
    lenient()
        .doAnswer(invocation -> {
          UUID custodian = invocation.getArgument(0);
          if (!invocation.getArgument(1).equals(custodians.get(custodian))) {
            throw new NotFoundException("The selected Bank custodian is unavailable");
          }
          return null;
        })
        .when(port)
        .requireCustodian(any(), any());
    lenient()
        .when(holderRepository.findByOrderIdAndId(eq(orderId), any()))
        .thenAnswer(invocation -> Optional.ofNullable(holders.get(invocation.getArgument(1))));
    lenient()
        .when(recipients.require(eq(orderId), any()))
        .thenAnswer(invocation -> designations.get(invocation.<UUID>getArgument(1)));
    lenient()
        .when(recipients.party(any()))
        .thenAnswer(invocation -> parties.get(invocation.<JobOrderMoneyRecipient>getArgument(0)));
    holders.put(source, JobOrderMoneyHolder.linked(orderId, sourceUser));
    holders.put(destination, JobOrderMoneyHolder.linked(orderId, destinationUser));
    custodians.put(sourceCustodian, sourceUser);
    custodians.put(destinationCustodian, destinationUser);
    custodians.put(personCustodian, personUser);
    designatePerson(personUser);
    designateAccount(account);
  }

  @Test
  void anAuthorisationOntoAHolderNeedsTheHoldersCurrentCustodian() {
    var attempt =
        attempt(
            JobOrderMoneyKind.PROVISION,
            withCustodian(Type.AUTHORISATION, sourceCustodian),
            null,
            null,
            null);

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aProvisionDepositOntoAHolderNeedsTheReceivingHoldersCustodian() {
    var attempt =
        attempt(
            JobOrderMoneyKind.PROVISION,
            withCustodian(Type.DEPOSIT, sourceCustodian),
            null,
            null,
            new Counterparty(personUser, null));

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aCollectionDepositNeedsTheDestinationsCustodian() {
    var attempt = collectionDeposit();

    assertCurrent(attempt);
    relink(destination);
    assertStale(attempt);
  }

  @Test
  void aCollectionDepositNeedsTheSameDepositor() {
    var attempt = collectionDeposit();

    relink(source);
    assertStale(attempt);
  }

  @Test
  void aRequesterReturnDepositNeedsTheDesignatedPersonAsDepositor() {
    var attempt =
        attempt(
            JobOrderMoneyKind.REQUESTER_RETURN,
            withCustodian(Type.DEPOSIT, destinationCustodian),
            destination,
            person,
            new Counterparty(personUser, null));

    assertCurrent(attempt);
    designatePerson(UUID.randomUUID());
    assertStale(attempt);
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderMoneyKind.class,
      names = {"PROVISION", "COLLECTION", "REQUESTER_RETURN"},
      mode = EnumSource.Mode.EXCLUDE)
  void aHolderDepositOfAnyOtherPurposeIsStale(JobOrderMoneyKind kind) {
    assertStale(
        attempt(
            kind,
            withCustodian(Type.DEPOSIT, destinationCustodian),
            destination,
            null,
            party(sourceUser)));
  }

  @Test
  void aCollectionWithdrawalNeedsTheSourcesCustodianAndPaysTheDestination() {
    var attempt =
        attempt(
            JobOrderMoneyKind.COLLECTION,
            withCustodian(Type.WITHDRAWAL, sourceCustodian),
            destination,
            null,
            party(destinationUser));

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aCollectionWithdrawalPaysOnlyTheCurrentDestination() {
    var attempt =
        attempt(
            JobOrderMoneyKind.COLLECTION,
            withCustodian(Type.WITHDRAWAL, sourceCustodian),
            destination,
            null,
            party(destinationUser));

    relink(destination);
    assertStale(attempt);
  }

  /**
   * A return the receiving holder itself books from the designated account binds nothing at the
   * holder, so the account's custodian need not be the holder's.
   */
  @Test
  void anUnboundReturnFromTheDesignatedAccountNeedsOnlyThatAccount() {
    var attempt =
        attempt(
            JobOrderMoneyKind.REQUESTER_RETURN,
            destination,
            withCustodian(Type.WITHDRAWAL, personCustodian),
            destination,
            designatedAccount,
            BigDecimal.ZERO,
            party(destinationUser));

    assertCurrent(attempt);
    designateAccount(UUID.randomUUID());
    assertStale(attempt);
  }

  @Test
  void aBoundReturnFromTheDesignatedAccountNeedsTheSourcesCustodian() {
    var attempt =
        attempt(
            JobOrderMoneyKind.REQUESTER_RETURN,
            source,
            withCustodian(Type.WITHDRAWAL, sourceCustodian),
            destination,
            designatedAccount,
            AMOUNT,
            party(destinationUser));

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aReturnFromADesignatedPersonNeedsThatPersonsCustodian() {
    var attempt =
        attempt(
            JobOrderMoneyKind.REQUESTER_RETURN,
            withCustodian(Type.WITHDRAWAL, personCustodian),
            destination,
            person,
            party(destinationUser));

    assertCurrent(attempt);
    designatePerson(UUID.randomUUID());
    assertStale(attempt);
  }

  @Test
  void aHandoverWithdrawalNeedsTheSourcesCustodian() {
    var attempt = handoverWithdrawal();

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aHandoverWithdrawalPaysOnlyTheCurrentlyDesignatedPerson() {
    var attempt = handoverWithdrawal();

    designatePerson(UUID.randomUUID());
    assertStale(attempt);
  }

  @Test
  void aSupersededDesignationTurnsItsHandoverStale() {
    var attempt = handoverWithdrawal();

    designations.get(person).supersede(UUID.randomUUID());
    assertStale(attempt);
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderMoneyKind.class,
      names = {"HANDOVER", "PURPOSE_HANDOVER"})
  void aHandoverTransferNeedsTheDesignatedAccountAsTarget(JobOrderMoneyKind kind) {
    var attempt =
        attempt(kind, transfer(account, destinationCustodian, true), null, designatedAccount, null);

    assertCurrent(attempt);
    designateAccount(UUID.randomUUID());
    assertStale(attempt);
  }

  @Test
  void aPurposeHandoverWithoutGamePaymentNeedsAnActiveDesignation() {
    var attempt =
        attempt(
            JobOrderMoneyKind.PURPOSE_HANDOVER,
            transfer(account, sourceCustodian, false),
            null,
            designatedAccount,
            null);

    assertCurrent(attempt);
    designations.get(designatedAccount).remove();
    assertStale(attempt);
  }

  @ParameterizedTest
  @EnumSource(
      value = Type.class,
      names = {"TRANSFER", "HOLDER_TRANSFER"})
  void aCollectionTransferNeedsTheDestinationsCustodianAsTarget(Type type) {
    var attempt =
        attempt(
            JobOrderMoneyKind.COLLECTION,
            custodianTransfer(type, sourceCustodian, destinationCustodian),
            destination,
            null,
            null);

    assertCurrent(attempt);
    relink(destination);
    assertStale(attempt);
  }

  @Test
  void aReturnHolderTransferNeedsTheDestinationsCustodianAsTarget() {
    var attempt =
        attempt(
            JobOrderMoneyKind.REQUESTER_RETURN,
            custodianTransfer(Type.HOLDER_TRANSFER, personCustodian, destinationCustodian),
            destination,
            person,
            null);

    assertCurrent(attempt);
    relink(destination);
    assertStale(attempt);
  }

  /** A corrected source holder no longer owns the custodian who pays the beneficiary. */
  @ParameterizedTest
  @EnumSource(
      value = JobOrderMoneySelection.Kind.class,
      names = {"LINKED", "ACCOUNTLESS"})
  void aSettlementWithdrawalNeedsTheSourcesCustodianAndPaysTheRecordedBeneficiary(
      JobOrderMoneySelection.Kind beneficiary) {
    UUID user = UUID.randomUUID();
    var attempt =
        beneficiary == JobOrderMoneySelection.Kind.LINKED
            ? settlement(
                withCustodian(Type.WITHDRAWAL, sourceCustodian),
                new JobOrderMoneySelection(beneficiary, user, null),
                party(user))
            : settlement(
                withCustodian(Type.WITHDRAWAL, sourceCustodian),
                new JobOrderMoneySelection(beneficiary, null, BENEFICIARY),
                new Counterparty(null, BENEFICIARY));

    assertCurrent(attempt);
    relink(source);
    assertStale(attempt);
  }

  @Test
  void aSettlementWithdrawalToAnExistingHolderSelectionIsStale() {
    assertStale(
        settlement(
            withCustodian(Type.WITHDRAWAL, sourceCustodian),
            new JobOrderMoneySelection(JobOrderMoneySelection.Kind.EXISTING, destination, null),
            party(destinationUser)));
  }

  @Test
  void aSettlementHolderTransferNeedsTheBeneficiarysActiveCustodianAsTarget() {
    var attempt =
        settlement(
            custodianTransfer(Type.HOLDER_TRANSFER, sourceCustodian, personCustodian),
            new JobOrderMoneySelection(JobOrderMoneySelection.Kind.LINKED, personUser, null),
            null);

    assertCurrent(attempt);
    custodians.remove(personCustodian);
    assertStale(attempt);
  }

  @Test
  void aSettlementHolderTransferToAnAccountlessBeneficiaryIsStale() {
    assertStale(
        settlement(
            custodianTransfer(Type.HOLDER_TRANSFER, sourceCustodian, personCustodian),
            new JobOrderMoneySelection(JobOrderMoneySelection.Kind.ACCOUNTLESS, null, BENEFICIARY),
            null));
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderMoneyKind.class,
      names = {
        "PROVISION",
        "RELEASE",
        "SHORTAGE",
        "PURPOSE_INFLOW",
        "PURPOSE_OUTFLOW",
        "CORRECTION"
      })
  void aHolderTransferOfAnEffectThatPaysNobodyIsStale(JobOrderMoneyKind kind) {
    assertStale(
        attempt(
            kind,
            custodianTransfer(Type.HOLDER_TRANSFER, sourceCustodian, destinationCustodian),
            destination,
            null,
            null));
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderMoneyKind.class,
      names = {"RELEASE", "SHORTAGE", "PURPOSE_INFLOW", "PURPOSE_OUTFLOW", "CORRECTION"})
  void aWithdrawalOfAnEffectThatPaysNobodyIsStale(JobOrderMoneyKind kind) {
    assertStale(
        attempt(
            kind,
            withCustodian(Type.WITHDRAWAL, sourceCustodian),
            destination,
            null,
            party(destinationUser)));
  }

  @Test
  void aMergedSourceHolderPaysThroughTheSurvivorsCustodian() {
    var attempt = handoverWithdrawal();
    UUID survivor = UUID.randomUUID();
    UUID survivorUser = UUID.randomUUID();
    holders.put(survivor, JobOrderMoneyHolder.linked(orderId, survivorUser));
    holders.get(source).retireInto(survivor);

    assertStale(attempt);
    custodians.put(sourceCustodian, survivorUser);
    assertCurrent(attempt);
  }

  private JobOrderLinkedMoneyAttempt collectionDeposit() {
    return attempt(
        JobOrderMoneyKind.COLLECTION,
        withCustodian(Type.DEPOSIT, destinationCustodian),
        destination,
        null,
        party(sourceUser));
  }

  private JobOrderLinkedMoneyAttempt handoverWithdrawal() {
    return attempt(
        JobOrderMoneyKind.HANDOVER,
        withCustodian(Type.WITHDRAWAL, sourceCustodian),
        null,
        person,
        party(personUser));
  }

  private JobOrderLinkedMoneyAttempt settlement(
      JobOrderBankSelection bank,
      JobOrderMoneySelection beneficiary,
      @Nullable Counterparty counterparty) {
    return attempt(
        JobOrderMoneyKind.SETTLEMENT, source, bank, null, null, beneficiary, AMOUNT, counterparty);
  }

  private JobOrderLinkedMoneyAttempt attempt(
      JobOrderMoneyKind kind,
      JobOrderBankSelection bank,
      @Nullable UUID destinationHolder,
      @Nullable UUID recipient,
      @Nullable Counterparty counterparty) {
    return attempt(kind, source, bank, destinationHolder, recipient, AMOUNT, counterparty);
  }

  private JobOrderLinkedMoneyAttempt attempt(
      JobOrderMoneyKind kind,
      UUID holder,
      JobOrderBankSelection bank,
      @Nullable UUID destinationHolder,
      @Nullable UUID recipient,
      BigDecimal binding,
      @Nullable Counterparty counterparty) {
    return attempt(
        kind,
        holder,
        bank,
        destinationHolder,
        recipient,
        new JobOrderMoneySelection(JobOrderMoneySelection.Kind.EXISTING, holder, null),
        binding,
        counterparty);
  }

  private JobOrderLinkedMoneyAttempt attempt(
      JobOrderMoneyKind kind,
      UUID holder,
      JobOrderBankSelection bank,
      @Nullable UUID destinationHolder,
      @Nullable UUID recipient,
      JobOrderMoneySelection selection,
      BigDecimal binding,
      @Nullable Counterparty counterparty) {
    var terms =
        new JobOrderLinkedMoneyAttempt.Terms(
            kind,
            holder,
            destinationHolder,
            recipient,
            null,
            selection,
            AMOUNT,
            BigDecimal.ZERO,
            RATE,
            BigDecimal.ZERO,
            JobOrderMoneyFeeFunding.NONE,
            binding,
            JobOrderLinkedPaymentTerms.reported(bank));
    return new JobOrderLinkedMoneyAttempt(
        orderId, UUID.randomUUID(), UUID.randomUUID(), terms, bank, counterparty, null);
  }

  private JobOrderBankSelection withCustodian(Type type, UUID custodian) {
    return new JobOrderBankSelection(
        type,
        null,
        account,
        custodian,
        null,
        null,
        type == Type.WITHDRAWAL ? Boolean.TRUE : null,
        null,
        null,
        null,
        null);
  }

  private JobOrderBankSelection transfer(UUID target, UUID targetCustodian, boolean reported) {
    return new JobOrderBankSelection(
        Type.TRANSFER,
        null,
        UUID.randomUUID(),
        sourceCustodian,
        target,
        targetCustodian,
        reported,
        null,
        null,
        null,
        null);
  }

  private JobOrderBankSelection custodianTransfer(Type type, UUID custodian, UUID targetCustodian) {
    boolean transfer = type == Type.TRANSFER;
    return new JobOrderBankSelection(
        type,
        null,
        transfer ? account : null,
        custodian,
        transfer ? UUID.randomUUID() : null,
        targetCustodian,
        transfer ? Boolean.TRUE : null,
        null,
        null,
        null,
        null);
  }

  private void designatePerson(UUID user) {
    var designation =
        new JobOrderMoneyRecipient(
            orderId, new JobOrderMoneySelection(JobOrderMoneySelection.Kind.LINKED, user, null));
    designations.put(person, designation);
    parties.put(designation, new JobOrderMoneyRecipients.Party(null, user, "Designated person"));
  }

  private void designateAccount(UUID bankAccount) {
    var designation = new JobOrderMoneyRecipient(orderId, bankAccount);
    designations.put(designatedAccount, designation);
    parties.put(designation, new JobOrderMoneyRecipients.Party(null, null, null));
  }

  private void relink(UUID holder) {
    holders.get(holder).replaceIdentity(UUID.randomUUID(), null);
  }

  private static Counterparty party(UUID user) {
    return new Counterparty(user, null);
  }

  private void assertCurrent(JobOrderLinkedMoneyAttempt attempt) {
    assertThatCode(() -> integrity.requireCurrent(order, attempt)).doesNotThrowAnyException();
  }

  private void assertStale(JobOrderLinkedMoneyAttempt attempt) {
    assertThatThrownBy(() -> integrity.requireCurrent(order, attempt))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessage(JobOrderLinkedMoneyAttempt.conflict().getMessage());
  }
}
