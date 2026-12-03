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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
 * Exercises a deposit from outside the Bank into an order's Bank account position through HTTP and
 * PostgreSQL: a collection from a personal holder and a requester return wait for the Bank employee
 * who confirms them and picks the receiving custodian, and only then credit the position
 * (REQ-ORDERS-069, REQ-ORDERS-071, REQ-ORDERS-075, REQ-BANK-061).
 */
@SpringBootTest
@Transactional
class JobOrderAccountDepositIntegrationTest {
  private static final String MONEY = "/api/v1/orders/{id}/money";
  private static final String SETTLEMENT = MONEY + "/movements/settlement";
  private static final String STAFF_REQUESTS = "/api/v1/bank/requests";
  private static final String FEE_SETTING = "operation.transfer_fee_rate";
  private static final String RATE = "0.005";
  private static final String HELD = "600000";
  private static final String COLLECTED = "400000";
  private static final String LEFT_WITH_HOLDER = "200000";

  @Autowired private ConfigurableWebApplicationContext context;
  @Autowired private OrgUnitRepository units;
  @Autowired private CustomJwtGrantedAuthoritiesConverter authorities;
  @Autowired private SystemSettings settings;
  @Autowired private JsonMapper json;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private BankAccessWorld world;
  private MockMvc mvc;
  private UUID profit;

  @BeforeEach
  void seed() {
    world = new BankAccessSeeder(context).seed();
    profit = units.findActiveProfitRootIds().getFirst();
    settings.putSettingValue(FEE_SETTING, RATE);
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void collectionWaitsForTheConfirmerCustodianAndCreditsTheAccountPosition() throws Exception {
    UUID order = heldOrder("1000000", Actor.MANAGEMENT);
    UUID account = world.account(Account.OWN_ORG_UNIT);
    long accountBefore = accountBalance(account);
    JsonNode source = holder(order);
    Map<String, Object> terms = collection(source);

    send(post(MONEY + "/movements/preview", order).with(writer()), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.sourceAfter").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.destinationAfter").value(COLLECTED))
        .andExpect(jsonPath("$.bank.disposition").value("PENDING"))
        .andExpect(jsonPath("$.bank.actualFee").value("2000"))
        .andExpect(jsonPath("$.bank.feeFunding").value("DEPOSITOR"))
        .andExpect(jsonPath("$.bank.orderSourceCharge").value(COLLECTED));

    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    var restated = new HashMap<>(terms);
    restated.put("amount", "300000");
    move(order, restated).andExpect(status().isConflict());
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders.length()").value(1))
        .andExpect(jsonPath("$.holders[0].amount").value(HELD))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("0"));

    confirm(pendingDeposit(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counterpartyUserId").value(world.user(Actor.MANAGEMENT).toString()))
        .andExpect(jsonPath("$.resultingTransactionId").isNotEmpty());

    JsonNode booked = response(money(order).andExpect(status().isOk()));
    assertThat(booked.path("holders")).hasSize(1);
    assertThat(booked.path("holders").path(0).path("amount").asString())
        .isEqualTo(LEFT_WITH_HOLDER);
    JsonNode position = booked.path("accountHoldings").path(0);
    assertThat(position.path("amount").asString()).isEqualTo(COLLECTED);
    assertThat(position.path("availableAmount").asString()).isEqualTo(COLLECTED);
    assertThat(booked.path("fees").asString()).isEqualTo("0");
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"))
        .andExpect(jsonPath("$.holderId").value(source.path("id").asString()))
        .andExpect(jsonPath("$.destinationHolderId").doesNotExist())
        .andExpect(jsonPath("$.destinationAccountHoldingId").value(position.path("id").asString()))
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.feeFunding").value("DEPOSITOR"));
    assertThat(accountBalance(account)).isEqualTo(accountBefore + 400000);

    entityManager.flush();
    assertThatThrownBy(() ->
            jdbc.update(
                "UPDATE job_order_money_operation SET destination_holder_id = holder_id"
                    + " WHERE order_id = ? AND operation_id = ?",
                order,
                operation(terms)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void rejectedCollectionKeepsItsBindingUntilABankReplacementIsConfirmed() throws Exception {
    UUID order = heldOrder("1000000", Actor.MANAGEMENT);
    Map<String, Object> terms = collection(holder(order));
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));

    reject(pendingDeposit()).andExpect(status().isOk());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("REJECTED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].availableAmount").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.replaceableOperationIds[0]").value(operation(terms).toString()));
    replace(order, terms, Map.of("revision", 1, "amount", COLLECTED, "outsideBank", true))
        .andExpect(status().isBadRequest());
    replace(order, terms, Map.of("revision", 1, "amount", COLLECTED, "provision", "1000"))
        .andExpect(status().isBadRequest());

    replace(order, terms, Map.of("revision", 1, "amount", COLLECTED))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"))
        .andExpect(jsonPath("$.linkedRevision").value(2));
    confirm(pendingDeposit(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
        .andExpect(status().isOk());

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].amount").value(LEFT_WITH_HOLDER))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value(COLLECTED))
        .andExpect(jsonPath("$.replaceableOperationIds").isEmpty());
  }

  @Test
  void reversedCollectionAsksForClarificationThatTheResponsibleWriterCorrects() throws Exception {
    UUID order = heldOrder("1000000", Actor.MANAGEMENT);
    Map<String, Object> terms = collection(holder(order));
    move(order, terms).andExpect(status().isOk());
    JsonNode posted =
        response(
            confirm(pendingDeposit(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
                .andExpect(status().isOk()));

    send(
            post(
                    "/api/v1/bank/transactions/{id}/reversal",
                    posted.path("resultingTransactionId").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of())
        .andExpect(status().isCreated());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CLARIFICATION"));
    JsonNode reversed = response(money(order).andExpect(status().isOk()));
    JsonNode source = reversed.path("holders").path(0);
    JsonNode position = reversed.path("accountHoldings").path(0);
    assertThat(source.path("amount").asString()).isEqualTo(LEFT_WITH_HOLDER);
    assertThat(position.path("amount").asString()).isEqualTo(COLLECTED);

    send(
            post(MONEY + "/corrections", order).with(writer()),
            Map.of(
                "operationId", UUID.randomUUID(),
                "entries", List.of(Map.of("originalOperationId", operation(terms), "amount", "0")),
                "holderVersions",
                    Map.of(
                        source.path("id").asString(), source.path("version").asLong(),
                        position.path("id").asString(), position.path("version").asLong()),
                "reason", "The Bank reversed the deposit"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("CORRECTION"));

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].amount").value(HELD))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("0"));
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CLARIFICATION"))
        .andExpect(jsonPath("$.clarificationResolved").value(true));
  }

  @Test
  void requesterReturnIntoThePositionWaitsAndReopensOnlyAfterConfirmation() throws Exception {
    UUID order = heldOrder("300000", Actor.EMPLOYEE_DEPOSIT);
    String recipient = designate(order, world.user(Actor.MANAGEMENT));
    handOverOutsideTheBank(order, recipient, "300000");
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));
    Map<String, Object> terms = requesterReturn(order, recipient, "150000");

    send(post(SETTLEMENT + "/preview", order).with(writer()), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.destinationAfter").value("150000"))
        .andExpect(jsonPath("$.reopens").value(true))
        .andExpect(jsonPath("$.bank.disposition").value("PENDING"))
        .andExpect(jsonPath("$.bank.feeFunding").value("DEPOSITOR"));
    send(post(SETTLEMENT, order).with(writer()), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value("300000"))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("0"));
    send(post(SETTLEMENT, order).with(writer()), requesterReturn(order, recipient, "200000"))
        .andExpect(status().isConflict());
    orderStatus(order).andExpect(jsonPath("$.status").value("COMPLETED"));

    confirm(pendingDeposit(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counterpartyUserId").value(world.user(Actor.MANAGEMENT).toString()));

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value("150000"))
        .andExpect(jsonPath("$.holders.length()").value(1))
        .andExpect(jsonPath("$.holders[0].amount").value("298500"))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("150000"))
        .andExpect(jsonPath("$.fees").value("1500"));
    orderStatus(order).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"))
        .andExpect(jsonPath("$.holderId").doesNotExist())
        .andExpect(jsonPath("$.destinationAccountHoldingId").isNotEmpty());

    long positionVersion =
        response(money(order).andExpect(status().isOk()))
            .path("accountHoldings")
            .path(0)
            .path("version")
            .asLong();
    assertThat(positionVersion).isPositive();
    JsonNode accounts =
        response(
            mvc.perform(get(MONEY + "/bank-accounts", order).with(writer()))
                .andExpect(status().isOk()));
    assertThat(accounts.path("settlementDeposit"))
        .anySatisfy(candidate -> {
          assertThat(candidate.path("id").asString())
              .isEqualTo(world.account(Account.OWN_ORG_UNIT).toString());
          assertThat(candidate.path("version").asLong()).isEqualTo(positionVersion);
        });
  }

  @Test
  void aDepositIntoThePositionTakesNoReceivingHolderCustodianOrChosenDepositor() throws Exception {
    UUID order = heldOrder("1000000", Actor.MANAGEMENT);
    JsonNode source = holder(order);
    UUID account = world.account(Account.OWN_ORG_UNIT);

    var toHolder = collection(source);
    toHolder.put("destinationUserId", world.user(Actor.EMPLOYEE_DEPOSIT));
    move(order, toHolder).andExpect(status().isBadRequest());
    var withProvision = collection(source);
    withProvision.put("provision", "1000");
    move(order, withProvision).andExpect(status().isBadRequest());
    for (Map<String, Object> bank :
        List.<Map<String, Object>>of(
            Map.of(
                "type",
                "DEPOSIT",
                "accountOnly",
                true,
                "accountId",
                account,
                "custodianId",
                world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER)),
            Map.of(
                "type",
                "DEPOSIT",
                "accountOnly",
                true,
                "accountId",
                account,
                "counterpartyUserId",
                world.user(Actor.EMPLOYEE_DEPOSIT)),
            Map.of(
                "type",
                "DEPOSIT",
                "accountOnly",
                true,
                "accountId",
                account,
                "orderFundedDepositFee",
                true),
            Map.of(
                "type",
                "DEPOSIT",
                "accountOnly",
                true,
                "accountId",
                account,
                "paymentReported",
                false))) {
      var terms = collection(source);
      terms.put("bank", bank);
      move(order, terms).andExpect(status().isBadRequest());
    }
    String recipient = designate(order, world.user(Actor.EMPLOYEE_DEPOSIT));
    var returnToHolder = requesterReturn(order, recipient, "100000");
    returnToHolder.put("destinationHolderId", source.path("id").asString());
    send(post(SETTLEMENT, order).with(writer()), returnToHolder).andExpect(status().isBadRequest());

    assertThat(linkedRequests("DEPOSIT", "PENDING")).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD))
        .andExpect(jsonPath("$.accountHoldings").isEmpty());
  }

  @ParameterizedTest
  @EnumSource(
      value = JobOrderBankSelection.Type.class,
      names = {"DEPOSIT", "HOLDER_TRANSFER"})
  void aBankCollectionOntoAPersonalHolderIsRefused(JobOrderBankSelection.Type type)
      throws Exception {
    UUID order = heldOrder("1000000", Actor.MANAGEMENT);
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
    Map<String, Object> terms = collection(holder(order));
    terms.put("destinationUserId", world.user(Actor.EMPLOYEE_DEPOSIT));
    terms.put("bank", bank);

    send(post(MONEY + "/movements/preview", order).with(writer()), terms)
        .andExpect(status().isBadRequest());
    move(order, terms).andExpect(status().isBadRequest());

    assertThat(linkedRequests(type.name(), "PENDING")).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders.length()").value(1))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD))
        .andExpect(jsonPath("$.accountHoldings").isEmpty());
  }

  @Test
  void anAccountOnlyReturnToAHolderIsRefusedAsInvalid() throws Exception {
    UUID order = heldOrder("300000", Actor.EMPLOYEE_DEPOSIT);
    String recipient = designate(order, world.user(Actor.MANAGEMENT));
    handOverOutsideTheBank(order, recipient, "300000");
    JsonNode receiving = holder(order);
    Map<String, Object> terms = requesterReturn(order, recipient, "150000");
    terms.put("destinationHolderId", receiving.path("id").asString());
    terms.put("destinationVersion", receiving.path("version").asLong());
    terms.put(
        "bank",
        Map.of(
            "type",
            "WITHDRAWAL",
            "accountOnly",
            true,
            "accountId",
            world.account(Account.OWN_ORG_UNIT),
            "paymentReported",
            true));

    send(post(SETTLEMENT + "/preview", order).with(writer()), terms)
        .andExpect(status().isBadRequest());
    send(post(SETTLEMENT, order).with(writer()), terms).andExpect(status().isBadRequest());

    assertThat(linkedRequests("WITHDRAWAL", "PENDING")).isEmpty();
    money(order).andExpect(status().isOk()).andExpect(jsonPath("$.netHandedOver").value("300000"));
  }

  private void handOverOutsideTheBank(UUID order, String recipient, String amount)
      throws Exception {
    JsonNode source = holder(order);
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
                amount,
                "rate",
                RATE,
                "bankHandling",
                false))
        .andExpect(status().isOk());
  }

  private UUID heldOrder(String target, Actor holder) throws Exception {
    JsonNode created =
        response(
            send(
                    post("/api/v1/orders/auec").with(writer()),
                    Map.of(
                        "responsibleOrgUnitId",
                        profit,
                        "requestingOrgUnitId",
                        world.pinned(Pin.OWN_STAFFEL),
                        "handle",
                        "Account deposit order",
                        "target",
                        target))
                .andExpect(status().isCreated()));
    UUID order = UUID.fromString(created.path("id").asString());
    send(
            post(MONEY + "/provisions", order).with(writer()),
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
                world.user(holder)))
        .andExpect(status().isOk());
    return order;
  }

  private Map<String, Object> collection(JsonNode source) {
    return new HashMap<>(
        Map.of(
            "operationId",
            UUID.randomUUID(),
            "kind",
            "COLLECTION",
            "sourceHolderId",
            source.path("id").asString(),
            "sourceVersion",
            source.path("version").asLong(),
            "destinationVersion",
            0,
            "amount",
            COLLECTED,
            "rate",
            RATE,
            "bankHandling",
            true,
            "bank",
            accountDeposit()));
  }

  private Map<String, Object> requesterReturn(UUID order, String recipient, String amount)
      throws Exception {
    JsonNode money = response(money(order).andExpect(status().isOk()));
    JsonNode position = money.path("accountHoldings").path(0);
    return new HashMap<>(
        Map.of(
            "operationId",
            UUID.randomUUID(),
            "kind",
            "REQUESTER_RETURN",
            "recipientId",
            recipient,
            "destinationVersion",
            position.isMissingNode() ? 0 : position.path("version").asLong(),
            "targetVersion",
            money.path("targetVersion").asLong(),
            "amount",
            amount,
            "rate",
            RATE,
            "bankHandling",
            true,
            "bank",
            accountDeposit()));
  }

  private Map<String, Object> accountDeposit() {
    return Map.of(
        "type",
        "DEPOSIT",
        "accountOnly",
        true,
        "accountId",
        world.account(Account.OWN_ORG_UNIT),
        "paymentReported",
        true);
  }

  private String designate(UUID order, UUID user) throws Exception {
    return response(
            send(post(MONEY + "/recipients", order).with(writer()), Map.of("userId", user))
                .andExpect(status().isCreated()))
        .path("id")
        .asString();
  }

  private JsonNode holder(UUID order) throws Exception {
    return response(money(order).andExpect(status().isOk())).path("holders").path(0);
  }

  private static UUID operation(Map<String, Object> terms) {
    return (UUID) terms.get("operationId");
  }

  private ResultActions move(UUID order, Map<String, ?> terms) throws Exception {
    return send(post(MONEY + "/movements", order).with(writer()), terms);
  }

  private ResultActions replace(UUID order, Map<String, Object> terms, Map<String, ?> repair)
      throws Exception {
    return send(
        post(MONEY + "/operations/{operation}/bank-replacement", order, operation(terms))
            .with(writer()),
        repair);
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

  private JsonNode pendingDeposit() throws Exception {
    List<JsonNode> deposits = linkedRequests("DEPOSIT", "PENDING");
    assertThat(deposits).hasSize(1);
    return deposits.getFirst();
  }

  private List<JsonNode> linkedRequests(String type, String state) throws Exception {
    JsonNode requests =
        response(
            mvc.perform(get("/api/v1/bank/org-units/requests").with(writer()))
                .andExpect(status().isOk()));
    List<JsonNode> matches = new ArrayList<>();
    for (JsonNode request : requests) {
      if ("AUEC_ORDER".equals(request.path("purposeKind").asString())
          && type.equals(request.path("type").asString())
          && state.equals(request.path("status").asString())) {
        matches.add(request);
      }
    }
    return matches;
  }

  private ResultActions confirm(JsonNode request, Actor staff, UUID custodian) throws Exception {
    return send(
        post(STAFF_REQUESTS + "/{request}/confirm", request.path("id").asString()).with(as(staff)),
        Map.of(
            "holderId",
            custodian,
            "version",
            request.path("version").asLong(),
            "ownerApprovalConfirmed",
            true,
            "staffNote",
            "Deposit received"));
  }

  private ResultActions reject(JsonNode request) throws Exception {
    return send(
        post(STAFF_REQUESTS + "/{request}/reject", request.path("id").asString())
            .with(as(Actor.MANAGEMENT)),
        Map.of("version", request.path("version").asLong(), "reason", "Not received"));
  }

  private long accountBalance(UUID account) throws Exception {
    return response(
            mvc.perform(get("/api/v1/bank/accounts/{account}", account).with(as(Actor.ADMIN)))
                .andExpect(status().isOk()))
        .path("account")
        .path("balance")
        .asLong();
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Map<String, ?> body)
      throws Exception {
    return mvc.perform(
        request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
  }

  private JsonNode response(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
  }

  private RequestPostProcessor writer() {
    return jwt()
        .jwt(token(Actor.MEMBER))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
            new OrgUnitContextualAuthority(Roles.LOGISTICIAN, profit));
  }

  private RequestPostProcessor as(Actor actor) {
    return jwt().jwt(token(actor)).authorities(authorities::convert);
  }

  private Jwt token(Actor actor) {
    return Jwt.withTokenValue("order-account-deposit-test")
        .header("alg", "none")
        .subject(world.user(actor).toString())
        .claim("preferred_username", world.username(actor))
        .claims(SecondFactorClaims::attest)
        .build();
  }
}
