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

package de.greluc.krt.profit.basetool.backend.bank.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Account;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Actor;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Holder;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Pin;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exercises the Bank side of settlements, requester returns and the first provision withdrawal
 * through HTTP and PostgreSQL: a settlement from a personal holder has no Bank form, and a
 * designated Bank account transfers its personal receipt back into an order account position the
 * member picks (REQ-ORDERS-072).
 */
@SpringBootTest
@Transactional
class JobOrderLinkedBankSettlementIntegrationTest {
  private static final String MONEY = "/api/v1/orders/{id}/money";
  private static final String SETTLEMENT = MONEY + "/movements/settlement";
  private static final String RATE = "0.005";
  private static final String HELD = "600000";
  private static final String HANDED_OVER = "300000";
  private static final String LEFT_WITH_HOLDER = "300000";
  private static final String RETURNED = "150000";
  private static final String WITHDRAWN = "4000000";
  private static final String JUSTIFICATION = "Move order funds";
  private static final String TERMS_INVALID =
      "The selected Bank terms do not match this order action.";

  @Autowired private ConfigurableWebApplicationContext context;
  @Autowired private OrgUnitRepository units;
  @Autowired private CustomJwtGrantedAuthoritiesConverter authorities;
  @Autowired private SystemSettings settings;
  @Autowired private JsonMapper json;

  private BankAccessWorld world;
  private MockMvc mvc;
  private UUID profit;

  @BeforeEach
  void seed() {
    world = new BankAccessSeeder(context).seed();
    profit = units.findActiveProfitRootIds().getFirst();
    settings.putSettingValue("operation.transfer_fee_rate", RATE);
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void aBankBeneficiarySettlementFromAPersonalHolderIsRefused() throws Exception {
    UUID order = fundedOrder("1000000");
    Map<String, Object> terms =
        settlement(
            holder(order), custodianWithdrawal(world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER)));

    refuseSettlement(order, terms);

    assertThat(linkedRequests()).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD))
        .andExpect(jsonPath("$.settled").value("0"))
        .andExpect(jsonPath("$.linkedAttempts").isEmpty());
  }

  /**
   * Neither an account-only Bank form nor Bank handling without a selection ({@code null}) turns a
   * settlement from a personal holder into a Bank payment.
   */
  @ParameterizedTest
  @NullSource
  @EnumSource(
      value = JobOrderBankSelection.Type.class,
      names = {"DEPOSIT", "WITHDRAWAL", "TRANSFER"})
  void aSettlementFromAPersonalHolderTakesNoOtherBankForm(@Nullable JobOrderBankSelection.Type type)
      throws Exception {
    UUID order = fundedOrder("1000000");
    Map<String, Object> terms = settlement(holder(order), type == null ? null : accountOnly(type));

    refuseSettlement(order, terms);

    assertThat(linkedRequests()).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD))
        .andExpect(jsonPath("$.settled").value("0"));
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderBankSelection.Type.class,
      names = {"DEPOSIT", "HOLDER_TRANSFER"})
  void aBankRequesterReturnOntoAPersonalHolderIsRefused(JobOrderBankSelection.Type type)
      throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    JsonNode source = holder(order);
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    send(
            post(MONEY + "/movements", order).with(writer()),
            Map.of(
                "operationId",
                UUID.randomUUID(),
                "kind",
                "HANDOVER",
                "sourceHolderId",
                source.path("id").asString(),
                "sourceVersion",
                source.path("version").asLong(),
                "recipientId",
                recipient,
                "targetVersion",
                0,
                "amount",
                HANDED_OVER,
                "rate",
                RATE,
                "bankHandling",
                false))
        .andExpect(status().isOk());
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));

    UUID receivingCustodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    boolean deposit = type == JobOrderBankSelection.Type.DEPOSIT;
    var bank =
        new HashMap<String, Object>(
            Map.of(
                "type",
                type,
                "custodianId",
                deposit ? receivingCustodian : world.holder(Holder.MANAGEMENT_HOLDER),
                "paymentReported",
                true));
    if (deposit) {
      bank.put("accountId", world.account(Account.OWN_ORG_UNIT));
    } else {
      bank.put("targetCustodianId", receivingCustodian);
    }

    refuseSettlement(order, returnOntoHolder(recipient, holder(order), bank));

    assertThat(linkedRequests()).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.holdings").value("298500"))
        .andExpect(jsonPath("$.holders[0].availableAmount").value("298500"));
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aWithdrawalFromTheDesignatedAccountOntoAPersonalHolderIsRefused(boolean withoutCustodian)
      throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    String recipient =
        designate(order, Map.of("bankAccountId", world.account(Account.OWN_ORG_UNIT)));
    handOverIntoTheDesignatedAccount(order, recipient);
    Map<String, Object> bank =
        withoutCustodian
            ? accountOnly(JobOrderBankSelection.Type.WITHDRAWAL)
            : custodianWithdrawal(world.holder(Holder.MANAGEMENT_HOLDER));

    refuseSettlement(order, returnOntoHolder(recipient, holder(order), bank));

    assertThat(pendingRequests("WITHDRAWAL")).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.returnableRecipientIds[0]").value(recipient));
  }

  @Test
  void aDesignatedAccountTransfersItsPersonalReceiptIntoThePickedPositionOnceTheBankConfirms()
      throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    UUID designated = world.account(Account.OWN_ORG_UNIT);
    UUID picked = world.account(Account.CARTEL);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    handOverIntoTheDesignatedAccount(order, recipient);
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.holders[0].amount").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.fees").value("0"));
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
    Map<String, Object> terms = transferReturn(order, recipient, RETURNED, writer());

    previewSettlement(order, terms, writer())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.sourceAfter").value("150000"))
        .andExpect(jsonPath("$.destinationAfter").value(RETURNED))
        .andExpect(jsonPath("$.reopens").value(true))
        .andExpect(jsonPath("$.bank.disposition").value("PENDING"))
        .andExpect(jsonPath("$.bank.actualFee").value("0"))
        .andExpect(jsonPath("$.bank.feeFunding").value("NONE"))
        .andExpect(jsonPath("$.bank.bankSourceDebit").value(RETURNED))
        .andExpect(jsonPath("$.bank.orderSourceCharge").value("0"));
    settle(order, terms, writer())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    settle(order, terms, writer())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    JsonNode request = pendingRequest("TRANSFER");
    assertThat(request.path("accountId").asString()).isEqualTo(designated.toString());
    assertThat(request.path("targetAccountId").asString()).isEqualTo(picked.toString());
    assertThat(request.hasNonNull("holderId")).isFalse();
    assertReturnableReceipt(order, recipient, 150000);
    settle(order, transferReturn(order, recipient, "150001", writer()), writer())
        .andExpect(status().isConflict());
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("0"));
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
    long designatedBefore = accountBalance(designated);
    long pickedBefore = accountBalance(picked);

    confirm(request, Actor.ADMIN, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resultingTransactionId").isNotEmpty());

    JsonNode booked = body(money(order).andExpect(status().isOk()));
    JsonNode position = booked.path("accountHoldings").path(0);
    assertThat(position.path("bankAccountId").asString()).isEqualTo(picked.toString());
    assertThat(position.path("amount").asString()).isEqualTo(RETURNED);
    assertThat(booked.path("netHandedOver").asString()).isEqualTo(RETURNED);
    assertThat(booked.path("holders").path(0).path("amount").asString())
        .isEqualTo(LEFT_WITH_HOLDER);
    assertThat(booked.path("fees").asString()).isEqualTo("0");
    orderStatus(order).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"))
        .andExpect(jsonPath("$.holderId").doesNotExist())
        .andExpect(jsonPath("$.destinationAccountHoldingId").value(position.path("id").asString()))
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.feeFunding").value("NONE"));
    assertThat(accountBalance(designated)).isEqualTo(designatedBefore - 150000);
    assertThat(accountBalance(picked)).isEqualTo(pickedBefore + 150000);
    assertReturnableReceipt(order, recipient, 150000);
  }

  @Test
  void aBankReversalOfTheReturnTransferRestoresTheReceiptAndThePosition() throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    UUID designated = world.account(Account.OWN_ORG_UNIT);
    UUID picked = world.account(Account.CARTEL);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    handOverIntoTheDesignatedAccount(order, recipient);
    long designatedBefore = accountBalance(designated);
    long pickedBefore = accountBalance(picked);
    Map<String, Object> terms = transferReturn(order, recipient, RETURNED, writer());
    settle(order, terms, writer()).andExpect(status().isOk());
    JsonNode posted =
        body(confirm(pendingRequest("TRANSFER"), Actor.ADMIN, null).andExpect(status().isOk()));

    send(
            post(
                    "/api/v1/bank/transactions/{id}/reversal",
                    posted.path("resultingTransactionId").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of())
        .andExpect(status().isCreated());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("REVERSED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("0"))
        .andExpect(jsonPath("$.fees").value("0"));
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
    assertReturnableReceipt(order, recipient, 300000);
    assertThat(accountBalance(designated)).isEqualTo(designatedBefore);
    assertThat(accountBalance(picked)).isEqualTo(pickedBefore);
  }

  @Test
  void aRejectedReturnTransferReleasesThePendingReturn() throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    UUID designated = world.account(Account.OWN_ORG_UNIT);
    UUID picked = world.account(Account.CARTEL);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    handOverIntoTheDesignatedAccount(order, recipient);
    long designatedBefore = accountBalance(designated);
    long pickedBefore = accountBalance(picked);
    Map<String, Object> terms = transferReturn(order, recipient, RETURNED, writer());
    settle(order, terms, writer()).andExpect(status().isOk());
    JsonNode request = pendingRequest("TRANSFER");
    assertReturnableReceipt(order, recipient, 150000);

    send(
            post("/api/v1/bank/requests/{id}/reject", request.path("id").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of("version", request.path("version").asLong(), "reason", "Not booked"))
        .andExpect(status().isOk());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("REJECTED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(HANDED_OVER))
        .andExpect(jsonPath("$.fees").value("0"));
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
    assertReturnableReceipt(order, recipient, 300000);
    assertThat(accountBalance(designated)).isEqualTo(designatedBefore);
    assertThat(accountBalance(picked)).isEqualTo(pickedBefore);
  }

  @Test
  void aTransferStaffWriterBooksTheReturnOfTheWholeReceiptDirectly() throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    UUID designated = world.account(Account.OWN_ORG_UNIT);
    UUID picked = world.account(Account.CARTEL);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    handOverIntoTheDesignatedAccount(order, recipient);
    RequestPostProcessor staff = writerAs(Actor.EMPLOYEE_TRANSFER);
    long designatedBefore = accountBalance(designated);
    long pickedBefore = accountBalance(picked);
    Map<String, Object> terms = transferReturn(order, recipient, HANDED_OVER, staff);

    previewSettlement(order, terms, staff)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sourceAfter").value("0"))
        .andExpect(jsonPath("$.destinationAfter").value(HANDED_OVER))
        .andExpect(jsonPath("$.bank.disposition").value("DIRECT"))
        .andExpect(jsonPath("$.bank.actualFee").value("0"))
        .andExpect(jsonPath("$.bank.bankSourceDebit").value(HANDED_OVER));
    settle(order, terms, staff)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"));

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value("0"))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value(HANDED_OVER))
        .andExpect(jsonPath("$.fees").value("0"))
        .andExpect(jsonPath("$.returnableRecipientIds").isEmpty());
    orderStatus(order).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    assertThat(accountBalance(designated)).isEqualTo(designatedBefore - 300000);
    assertThat(accountBalance(picked)).isEqualTo(pickedBefore + 300000);
    assertThat(personalReturnAccounts(order, staff).propertyNames()).isEmpty();
  }

  @Test
  void personalReturnAccountsOfferTheDesignationToAWriterWithATransferRouteWhileAReceiptIsLeft()
      throws Exception {
    UUID order = fundedOrder(HANDED_OVER);
    UUID designated = world.account(Account.OWN_ORG_UNIT);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    // Lets the Bank management read the order's Bank choices without being a unit writer.
    designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    assertThat(personalReturnAccounts(order, writer()).propertyNames()).isEmpty();

    handOverIntoTheDesignatedAccount(order, recipient);

    JsonNode offered = personalReturnAccounts(order, writer());
    assertThat(offered.propertyNames()).containsExactly(recipient);
    assertThat(offered.path(recipient).asString()).isEqualTo(designated.toString());
    assertThat(personalReturnAccounts(order, writerAs(Actor.SK_LEAD)).propertyNames()).isEmpty();
    assertThat(personalReturnAccounts(order, as(Actor.MANAGEMENT)).propertyNames()).isEmpty();
    settle(order, transferReturn(order, recipient, HANDED_OVER, writer()), writer())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    assertThat(personalReturnAccounts(order, writer()).propertyNames()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void actualFirstWithdrawalCreditsTheNetProvisionAndFundsItsFeeFromTheBank(boolean coversFee)
      throws Exception {
    UUID order = createOrder("8000000");
    UUID account = world.account(Account.OWN_ORG_UNIT);
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    depositBank(account, custodian, coversFee ? "3020000" : "3000000");
    Map<String, Object> terms =
        firstWithdrawal(order, accountOnly(JobOrderBankSelection.Type.WITHDRAWAL));
    JsonNode preview =
        body(
            previewFirstWithdrawal(order, terms, writer())
                .andExpect(jsonPath("$.bank.disposition").value("PENDING")));
    terms.put("rate", preview.path("bank").path("rate").asString());
    send(post(MONEY + "/provisions", order).with(writer()), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    JsonNode request = pendingRequest("WITHDRAWAL");
    assertThat(request.hasNonNull("holderId")).isFalse();
    if (!coversFee) {
      confirm(request, Actor.ADMIN, custodian)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("BANK_OVERDRAFT"));
      money(order)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.provided").value("0"))
          .andExpect(jsonPath("$.holdings").value("0"));
      participations(order)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.moneyCommitments[0].outstanding").value(WITHDRAWN));
      return;
    }
    confirm(request, Actor.ADMIN, custodian)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counterpartyUserId").value(world.user(Actor.MANAGEMENT).toString()))
        .andExpect(jsonPath("$.resultingTransactionId").isNotEmpty());
    assertFirstWithdrawalBooked(order, account);
  }

  @Test
  void aBankStaffWriterNamesTheCustodianAndBooksTheFirstWithdrawalDirectly() throws Exception {
    UUID order = createOrder("8000000");
    UUID account = world.account(Account.OWN_ORG_UNIT);
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    depositBank(account, custodian, "3020000");
    RequestPostProcessor staff = writerAs(Actor.EMPLOYEE_WITHDRAW);
    Map<String, Object> terms = firstWithdrawal(order, custodianWithdrawal(custodian));
    JsonNode preview =
        body(
            previewFirstWithdrawal(order, terms, staff)
                .andExpect(jsonPath("$.bank.disposition").value("DIRECT")));
    terms.put("rate", preview.path("bank").path("rate").asString());

    send(post(MONEY + "/provisions", order).with(staff), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"));

    assertFirstWithdrawalBooked(order, account);
  }

  private ResultActions participations(UUID order) throws Exception {
    return mvc.perform(get("/api/v1/orders/{id}/participations", order).with(writer()));
  }

  private void depositBank(UUID account, UUID custodian, String amount) throws Exception {
    send(
            post("/api/v1/bank/deposits").with(as(Actor.ADMIN)),
            Map.of("accountId", account, "holderId", custodian, "amount", amount))
        .andExpect(status().isCreated());
  }

  private Map<String, Object> firstWithdrawal(UUID order, Map<String, Object> bank)
      throws Exception {
    send(
            put("/api/v1/orders/{id}/participations/{unitId}/money-commitment", order, profit)
                .with(writer()),
            Map.of("amount", WITHDRAWN))
        .andExpect(status().isNoContent());
    String commitment =
        body(participations(order).andExpect(status().isOk()))
            .path("moneyCommitments")
            .get(0)
            .path("id")
            .asString();
    return new HashMap<>(
        Map.of(
            "operationId",
            UUID.randomUUID(),
            "amount",
            WITHDRAWN,
            "bankHandling",
            true,
            "holderVersion",
            0,
            "holderUserId",
            world.user(Actor.MANAGEMENT),
            "commitmentId",
            commitment,
            "bank",
            bank));
  }

  /**
   * Previews the first withdrawal and pins that the funding account bears the principal and the 0.5
   * % fee: 4,000,000 + 20,000.
   */
  private ResultActions previewFirstWithdrawal(
      UUID order, Map<String, Object> terms, RequestPostProcessor caller) throws Exception {
    return send(post(MONEY + "/provisions/preview", order).with(caller), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resultingHolding").value(WITHDRAWN))
        .andExpect(jsonPath("$.bank.actualFee").value("20000"))
        .andExpect(jsonPath("$.bank.feeFunding").value("BANK_SOURCE"))
        .andExpect(jsonPath("$.bank.bankSourceDebit").value("4020000"))
        .andExpect(jsonPath("$.bank.orderSourceCharge").value("0"));
  }

  private void assertFirstWithdrawalBooked(UUID order, UUID account) throws Exception {
    assertThat(accountBalance(account)).isZero();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.provided").value(WITHDRAWN))
        .andExpect(jsonPath("$.holdings").value(WITHDRAWN))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(WITHDRAWN))
        .andExpect(jsonPath("$.fees").value("0"))
        .andExpect(jsonPath("$.linkedAttempts[0].actualFee").value("20000"))
        .andExpect(jsonPath("$.linkedAttempts[0].feeFunding").value("BANK_SOURCE"));
    participations(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.moneyCommitments[0].outstanding").value("0"))
        .andExpect(jsonPath("$.moneyCommitments[0].changes[1].reason").value("FULFILLED"));
  }

  private Map<String, Object> settlement(JsonNode source, @Nullable Map<String, Object> bank) {
    var terms =
        new HashMap<String, Object>(
            Map.of(
                "operationId",
                UUID.randomUUID(),
                "kind",
                "SETTLEMENT",
                "sourceHolderId",
                source.path("id").asString(),
                "sourceVersion",
                source.path("version").asLong(),
                "destinationName",
                "Actual accountless beneficiary",
                "amount",
                "300000",
                "rate",
                RATE,
                "bankHandling",
                true));
    if (bank != null) {
      terms.put("bank", bank);
    }
    return terms;
  }

  private static Map<String, Object> returnOntoHolder(
      String recipient, JsonNode receiving, Map<String, Object> bank) {
    return Map.of(
        "operationId",
        UUID.randomUUID(),
        "kind",
        "REQUESTER_RETURN",
        "recipientId",
        recipient,
        "destinationHolderId",
        receiving.path("id").asString(),
        "destinationVersion",
        receiving.path("version").asLong(),
        "targetVersion",
        0,
        "amount",
        RETURNED,
        "rate",
        RATE,
        "bankHandling",
        true,
        "bank",
        bank);
  }

  /**
   * Builds a requester return that transfers a designated account's personal receipt into the
   * order's position on the KRT account, picked from the caller's settlement deposit list.
   */
  private Map<String, Object> transferReturn(
      UUID order, String recipient, String amount, RequestPostProcessor caller) throws Exception {
    JsonNode position = settlementCandidate(bankAccounts(order, caller), Account.CARTEL);
    return Map.of(
        "operationId",
        UUID.randomUUID(),
        "kind",
        "REQUESTER_RETURN",
        "recipientId",
        recipient,
        "targetVersion",
        body(money(order).andExpect(status().isOk())).path("targetVersion").asLong(),
        "destinationVersion",
        position.path("version").asLong(),
        "amount",
        amount,
        "rate",
        RATE,
        "bankHandling",
        true,
        "bank",
        accountOnly(JobOrderBankSelection.Type.TRANSFER));
  }

  private Map<String, Object> custodianWithdrawal(UUID custodian) {
    return Map.of(
        "type",
        "WITHDRAWAL",
        "accountId",
        world.account(Account.OWN_ORG_UNIT),
        "custodianId",
        custodian,
        "paymentReported",
        true,
        "justification",
        JUSTIFICATION);
  }

  /**
   * Builds an account-only selection debiting the own Staffel's account; a transfer credits KRT.
   */
  private Map<String, Object> accountOnly(JobOrderBankSelection.Type type) {
    var bank =
        new HashMap<String, Object>(
            Map.of(
                "type",
                type,
                "accountOnly",
                true,
                "accountId",
                world.account(Account.OWN_ORG_UNIT),
                "justification",
                JUSTIFICATION));
    if (type == JobOrderBankSelection.Type.TRANSFER) {
      bank.put("targetAccountId", world.account(Account.CARTEL));
    } else {
      bank.put("paymentReported", true);
    }
    return bank;
  }

  /**
   * Hands the holder's money to a designation that names a Bank account: a deposit into that
   * account, confirmed by an employee who picks the receiving custodian.
   */
  private void handOverIntoTheDesignatedAccount(UUID order, String recipient) throws Exception {
    JsonNode money = body(money(order).andExpect(status().isOk()));
    JsonNode source = money.path("holders").get(0);
    send(
            post(MONEY + "/movements", order).with(writer()),
            Map.of(
                "operationId",
                UUID.randomUUID(),
                "kind",
                "HANDOVER",
                "sourceHolderId",
                source.path("id").asString(),
                "sourceVersion",
                source.path("version").asLong(),
                "recipientId",
                recipient,
                "targetVersion",
                money.path("targetVersion").asLong(),
                "amount",
                HANDED_OVER,
                "rate",
                RATE,
                "bankHandling",
                true,
                "bank",
                Map.of("type", "DEPOSIT", "accountOnly", true, "paymentReported", true)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    confirm(pendingRequest("DEPOSIT"), Actor.ADMIN, world.holder(Holder.MANAGEMENT_HOLDER))
        .andExpect(status().isOk());
  }

  /**
   * Pins the designation's returnable personal receipt: a return one aUEC above it falls short by
   * exactly one aUEC.
   */
  private void assertReturnableReceipt(UUID order, String recipient, long expected)
      throws Exception {
    previewSettlement(
            order,
            transferReturn(order, recipient, String.valueOf(expected + 1), writer()),
            writer())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shortfall").value("1"));
  }

  private void refuseSettlement(UUID order, Map<String, ?> terms) throws Exception {
    previewSettlement(order, terms, writer())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value(TERMS_INVALID));
    settle(order, terms, writer())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value(TERMS_INVALID));
  }

  private ResultActions previewSettlement(
      UUID order, Map<String, ?> terms, RequestPostProcessor caller) throws Exception {
    return send(post(SETTLEMENT + "/preview", order).with(caller), terms);
  }

  private ResultActions settle(UUID order, Map<String, ?> terms, RequestPostProcessor caller)
      throws Exception {
    return send(post(SETTLEMENT, order).with(caller), terms);
  }

  private JsonNode bankAccounts(UUID order, RequestPostProcessor caller) throws Exception {
    return body(
        mvc.perform(get(MONEY + "/bank-accounts", order).with(caller)).andExpect(status().isOk()));
  }

  private JsonNode personalReturnAccounts(UUID order, RequestPostProcessor caller)
      throws Exception {
    return bankAccounts(order, caller).path("personalReturnAccounts");
  }

  private JsonNode settlementCandidate(JsonNode accounts, Account account) {
    String id = world.account(account).toString();
    for (JsonNode candidate : accounts.path("settlementDeposit")) {
      if (id.equals(candidate.path("id").asString())) {
        return candidate;
      }
    }
    throw new AssertionError("The settlement deposit list does not offer " + account);
  }

  private String designate(UUID order, Map<String, ?> party) throws Exception {
    return body(send(post(MONEY + "/recipients", order).with(writer()), party)
            .andExpect(status().isCreated()))
        .path("id")
        .asString();
  }

  private JsonNode holder(UUID order) throws Exception {
    return body(money(order).andExpect(status().isOk())).path("holders").get(0);
  }

  private UUID createOrder(String target) throws Exception {
    JsonNode created =
        body(
            send(
                    post("/api/v1/orders/auec").with(writer()),
                    Map.of(
                        "responsibleOrgUnitId",
                        profit,
                        "requestingOrgUnitId",
                        world.pinned(Pin.OWN_STAFFEL),
                        "handle",
                        "Settlement order",
                        "target",
                        target))
                .andExpect(status().isCreated()));
    return UUID.fromString(created.path("id").asString());
  }

  private UUID fundedOrder(String target) throws Exception {
    UUID id = createOrder(target);
    send(
            post(MONEY + "/provisions", id).with(writer()),
            Map.of(
                "operationId",
                UUID.randomUUID(),
                "amount",
                HELD,
                "bankHandling",
                false,
                "holderVersion",
                0,
                "holderUserId",
                world.user(Actor.EMPLOYEE_DEPOSIT)))
        .andExpect(status().isOk());
    return id;
  }

  private static UUID operation(Map<String, Object> terms) {
    return (UUID) terms.get("operationId");
  }

  private ResultActions money(UUID order) throws Exception {
    return mvc.perform(get(MONEY, order).with(writer()));
  }

  private ResultActions orderStatus(UUID order) throws Exception {
    return mvc.perform(get("/api/v1/orders/{id}", order).with(writer())).andExpect(status().isOk());
  }

  private ResultActions outcome(UUID order, UUID operation) throws Exception {
    return mvc.perform(get(MONEY + "/operations/{operation}", order, operation).with(writer()));
  }

  private long accountBalance(UUID account) throws Exception {
    return body(mvc.perform(get("/api/v1/bank/accounts/{id}", account).with(as(Actor.ADMIN)))
            .andExpect(status().isOk()))
        .path("account")
        .path("balance")
        .asLong();
  }

  private JsonNode pendingRequest(String type) throws Exception {
    List<JsonNode> pending = pendingRequests(type);
    assertThat(pending).hasSize(1);
    return pending.getFirst();
  }

  private List<JsonNode> pendingRequests(String type) throws Exception {
    return linkedRequests().stream()
        .filter(request ->
            type.equals(request.path("type").asString())
                && "PENDING".equals(request.path("status").asString()))
        .toList();
  }

  private List<JsonNode> linkedRequests() throws Exception {
    var requests =
        body(
            mvc.perform(get("/api/v1/bank/org-units/requests").with(writer()))
                .andExpect(status().isOk()));
    List<JsonNode> linked = new ArrayList<>();
    for (JsonNode request : requests) {
      if ("AUEC_ORDER".equals(request.path("purposeKind").asString())) {
        linked.add(request);
      }
    }
    return linked;
  }

  private ResultActions confirm(JsonNode request, Actor staff, @Nullable UUID custodian)
      throws Exception {
    var decision =
        new HashMap<String, Object>(
            Map.of(
                "version",
                request.path("version").asLong(),
                "ownerApprovalConfirmed",
                true,
                "staffNote",
                "Approval checked"));
    if (custodian != null) {
      decision.put("holderId", custodian);
    }
    return send(
        post("/api/v1/bank/requests/{id}/confirm", request.path("id").asString()).with(as(staff)),
        decision);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Map<String, ?> terms)
      throws Exception {
    return mvc.perform(
        request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(terms)));
  }

  private JsonNode body(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
  }

  private RequestPostProcessor writer() {
    return writerAs(Actor.MEMBER);
  }

  /** Signs in as the actor with the responsible unit's logistician grant, a unit writer. */
  private RequestPostProcessor writerAs(Actor actor) {
    return jwt()
        .jwt(token(actor))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
            new OrgUnitContextualAuthority(Roles.LOGISTICIAN, profit));
  }

  private RequestPostProcessor as(Actor actor) {
    return jwt().jwt(token(actor)).authorities(authorities::convert);
  }

  private Jwt token(Actor actor) {
    return Jwt.withTokenValue("linked-settlement-test")
        .header("alg", "none")
        .subject(world.user(actor).toString())
        .claim("preferred_username", world.username(actor))
        .claims(SecondFactorClaims::attest)
        .build();
  }
}
