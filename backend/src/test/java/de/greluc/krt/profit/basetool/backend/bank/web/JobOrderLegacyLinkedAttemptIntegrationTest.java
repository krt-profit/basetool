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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Account;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Actor;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Holder;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Pin;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort.Counterparty;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderMoneyKind;
import de.greluc.krt.profit.basetool.backend.joborder.internal.LegacyLinkedMoneyAttempts;
import de.greluc.krt.profit.basetool.backend.joborder.internal.LegacyLinkedMoneyAttempts.Attempt;
import de.greluc.krt.profit.basetool.backend.joborder.internal.LegacyLinkedMoneyAttempts.Submitted;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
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
 * Exercises order Bank attempts in the holder-based forms ADR-0438 retired, seeded below the
 * order's refusals, through HTTP and PostgreSQL: the Bank confirms, rejects, replaces and reverses
 * them by the rules they were submitted under (REQ-ORDERS-072, REQ-ORDERS-075).
 */
@SpringBootTest
@Transactional
class JobOrderLegacyLinkedAttemptIntegrationTest {
  private static final String MONEY = "/api/v1/orders/{id}/money";
  private static final String REPLACEMENT = MONEY + "/operations/{operation}/bank-replacement";
  private static final String STAFF_REQUESTS = "/api/v1/bank/requests/{id}";
  private static final String FEE_RATE_SETTING = "operation.transfer_fee_rate";
  private static final String RATE = "0.005";
  private static final String HELD = "600000";
  private static final String PAID = "300000";
  private static final String PAID_FEE = "1500";
  private static final String HELD_AFTER_PAYMENT = "298500";
  private static final String BANK_FUNDS = "1000000";
  private static final String BENEFICIARY = "Actual accountless beneficiary";
  private static final String PAYEE = "Requester who was paid";
  private static final String DEPOSITOR = "Actual accountless depositor";
  private static final String JUSTIFICATION = "Pay the order party";
  private static final String STALE =
      "The linked payment attempt changed. Recover its current outcome before retrying.";
  private static final String TERMS_INVALID =
      "The selected Bank terms do not match this order action.";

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
  private LegacyLinkedMoneyAttempts legacy;

  @BeforeEach
  void seed() {
    world = new BankAccessSeeder(context).seed();
    profit = units.findActiveProfitRootIds().getFirst();
    settings.putSettingValue(FEE_RATE_SETTING, RATE);
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    legacy = new LegacyLinkedMoneyAttempts(context);
  }

  @Test
  void aLegacySettlementBindsItsSourceUntilTheBankPaysTheBeneficiary() throws Exception {
    UUID order = fundedOrder("1000000");
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    fundBank(Account.CARTEL, custodian);
    Submitted settlement = submit(settlement(order, custodian));

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].amount").value(HELD))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD_AFTER_PAYMENT))
        .andExpect(jsonPath("$.settled").value("0"));
    confirm(request(order, settlement), Actor.EMPLOYEE_WITHDRAW, custodian, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resultingTransactionId").isNotEmpty())
        .andExpect(jsonPath("$.counterpartyHandle").value(BENEFICIARY));

    outcome(order, settlement).andExpect(jsonPath("$.state").value("POSTED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders[0].amount").value(HELD_AFTER_PAYMENT))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD_AFTER_PAYMENT))
        .andExpect(jsonPath("$.settled").value(PAID))
        .andExpect(jsonPath("$.fees").value(PAID_FEE));
  }

  @Test
  void aCorrectedSourceHolderIsNotPaidThroughTheLegacyCustodian() throws Exception {
    UUID order = fundedOrder("1000000");
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    fundBank(Account.CARTEL, custodian);
    Submitted settlement = submit(settlement(order, custodian));
    JsonNode source = holder(order);
    send(
            patch(MONEY + "/holders/{holder}/identity", order, source.path("id").asString())
                .with(writer()),
            Map.of(
                "kind", "CORRECT_LINK",
                "version", source.path("version").asLong(),
                "userId", world.user(Actor.MANAGEMENT)))
        .andExpect(status().isNoContent());

    confirm(request(order, settlement), Actor.EMPLOYEE_WITHDRAW, custodian, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value(STALE));

    outcome(order, settlement).andExpect(jsonPath("$.state").value("WAITING"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holdings").value(HELD))
        .andExpect(jsonPath("$.holders[0].availableAmount").value(HELD_AFTER_PAYMENT))
        .andExpect(jsonPath("$.settled").value("0"));
  }

  @Test
  void aRejectedLegacyHandoverKeepsItsBindingUntilItsReplacementInTheSameFormIsPaid()
      throws Exception {
    UUID order = fundedOrder("500000");
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    fundBank(Account.CARTEL, custodian);
    fundBank(Account.OWN_ORG_UNIT, custodian);
    Submitted handover =
        submit(handover(order, designate(order, Map.of("name", PAYEE)), custodian));
    BankRequest original = request(order, handover);
    reject(original).andExpect(status().isOk());
    settings.putSettingValue(FEE_RATE_SETTING, "0.01");

    outcome(order, handover)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("REJECTED"))
        .andExpect(jsonPath("$.amount").value(PAID));
    mvc.perform(get(REPLACEMENT, order, handover.operationId()).with(writer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision").value(1))
        .andExpect(jsonPath("$.amount").value(PAID))
        .andExpect(jsonPath("$.rate").value(RATE))
        .andExpect(jsonPath("$.actualFee").value(PAID_FEE))
        .andExpect(jsonPath("$.accountChangeAllowed").value(true));
    assertFigures(order, HELD, "0", "0", "IN_PROGRESS");
    money(order).andExpect(jsonPath("$.holders[0].availableAmount").value(HELD_AFTER_PAYMENT));
    replace(
            order,
            handover,
            Map.of(
                "revision",
                1,
                "amount",
                PAID,
                "bank",
                withdrawalBody(
                    world.account(Account.CARTEL), world.holder(Holder.MANAGEMENT_HOLDER))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value(TERMS_INVALID));

    replace(
            order,
            handover,
            Map.of(
                "revision",
                1,
                "amount",
                PAID,
                "accountId",
                world.account(Account.OWN_ORG_UNIT),
                "justification",
                JUSTIFICATION))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"))
        .andExpect(jsonPath("$.linkedRevision").value(2));
    confirm(request(original.id()), Actor.MANAGEMENT, custodian, null)
        .andExpect(status().isConflict());
    confirm(request(order, handover), Actor.MANAGEMENT, custodian, null).andExpect(status().isOk());

    outcome(order, handover)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"))
        .andExpect(jsonPath("$.fee").value(PAID_FEE));
    assertFigures(order, HELD_AFTER_PAYMENT, PAID, PAID_FEE, "IN_PROGRESS");
  }

  @Test
  void aRejectedLegacyHandoverIsRecordedOutsideTheBank() throws Exception {
    UUID order = fundedOrder("500000");
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    fundBank(Account.CARTEL, custodian);
    Submitted handover =
        submit(handover(order, designate(order, Map.of("name", PAYEE)), custodian));
    reject(request(order, handover)).andExpect(status().isOk());

    replace(order, handover, Map.of("revision", 1, "amount", PAID, "outsideBank", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bankHandling").value(false))
        .andExpect(jsonPath("$.state").value("POSTED"));

    assertFigures(order, HELD_AFTER_PAYMENT, PAID, PAID_FEE, "IN_PROGRESS");
  }

  @Test
  void aRecordedRepairAnswersItsRepeatAfterTheOrderWasRejected() throws Exception {
    UUID order = fundedOrder("500000");
    UUID custodian = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    fundBank(Account.CARTEL, custodian);
    Submitted handover =
        submit(handover(order, designate(order, Map.of("name", PAYEE)), custodian));
    reject(request(order, handover)).andExpect(status().isOk());
    Map<String, ?> repair = Map.of("revision", 1, "amount", PAID, "outsideBank", true);
    replace(order, handover, repair).andExpect(status().isOk());
    JsonNode current =
        body(
            mvc.perform(get("/api/v1/orders/{id}", order).with(writer()))
                .andExpect(status().isOk()));
    send(
            put("/api/v1/orders/{id}/status", order).with(writer()),
            Map.of("status", "REJECTED", "version", current.path("lifecycleVersion").asLong()))
        .andExpect(status().isOk());

    replace(order, handover, repair)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.operationId").value(handover.operationId().toString()))
        .andExpect(jsonPath("$.bankHandling").value(false))
        .andExpect(jsonPath("$.state").value("POSTED"));

    assertFigures(order, HELD_AFTER_PAYMENT, PAID, PAID_FEE, "REJECTED");
  }

  @Test
  void aRejectedLegacyProvisionDepositIsRecordedOutsideTheBank() throws Exception {
    UUID order = fundedOrder("1000000");
    String deposited = "100000";
    Submitted deposit =
        submit(
            new Attempt(
                order,
                JobOrderMoneyKind.PROVISION,
                holderId(order),
                null,
                null,
                new BigDecimal(deposited),
                new JobOrderBankSelection(
                    JobOrderBankSelection.Type.DEPOSIT,
                    null,
                    world.account(Account.OWN_ORG_UNIT),
                    world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER),
                    null,
                    null,
                    true,
                    null,
                    null,
                    DEPOSITOR,
                    null),
                new Counterparty(null, DEPOSITOR)));
    reject(request(order, deposit)).andExpect(status().isOk());

    replace(order, deposit, Map.of("revision", 1, "amount", deposited, "outsideBank", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bankHandling").value(false))
        .andExpect(jsonPath("$.state").value("POSTED"));

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.provided").value("700000"))
        .andExpect(jsonPath("$.holdings").value("700000"))
        .andExpect(jsonPath("$.linkedAttempts[0].state").value("REJECTED"));
  }

  /**
   * A Bank reversal of a legacy handover transfer gives a pure Bank-only handover back to the same
   * holder, while one reported as paid in the game keeps its figures and needs clarification.
   */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBankReversalOfALegacyHandoverTransferRestoresOnlyAPureHandover(boolean gamePayment)
      throws Exception {
    UUID order = fundedOrder("400000");
    UUID source = world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER);
    UUID target = gamePayment ? world.holder(Holder.MANAGEMENT_HOLDER) : source;
    UUID designated = world.account(Account.SPECIAL_SHARED);
    fundBank(Account.CARTEL, source);
    String recipient = designate(order, Map.of("bankAccountId", designated));
    Submitted handover =
        submit(
            new Attempt(
                order,
                gamePayment ? JobOrderMoneyKind.HANDOVER : JobOrderMoneyKind.PURPOSE_HANDOVER,
                holderId(order),
                UUID.fromString(recipient),
                null,
                new BigDecimal("400000"),
                new JobOrderBankSelection(
                    JobOrderBankSelection.Type.TRANSFER,
                    null,
                    world.account(Account.CARTEL),
                    source,
                    designated,
                    target,
                    gamePayment,
                    null,
                    null,
                    null,
                    JUSTIFICATION),
                null));
    assertFigures(order, HELD, "0", "0", "IN_PROGRESS");
    JsonNode booked =
        body(
            confirm(request(order, handover), Actor.MANAGEMENT, source, target)
                .andExpect(status().isOk()));
    String heldAfterHandover = gamePayment ? "198000" : "200000";
    String fee = gamePayment ? "2000" : "0";
    assertFigures(order, heldAfterHandover, "400000", fee, "COMPLETED");

    send(
            post(
                    "/api/v1/bank/transactions/{id}/reversal",
                    booked.path("resultingTransactionId").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of())
        .andExpect(status().isCreated());

    outcome(order, handover)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value(gamePayment ? "CLARIFICATION" : "REVERSED"));
    if (gamePayment) {
      assertFigures(order, heldAfterHandover, "400000", fee, "COMPLETED");
    } else {
      assertFigures(order, HELD, "0", "0", "IN_PROGRESS");
    }
  }

  private Attempt settlement(UUID order, UUID custodian) throws Exception {
    return new Attempt(
        order,
        JobOrderMoneyKind.SETTLEMENT,
        holderId(order),
        null,
        BENEFICIARY,
        new BigDecimal(PAID),
        withdrawal(world.account(Account.CARTEL), custodian),
        new Counterparty(null, BENEFICIARY));
  }

  private Attempt handover(UUID order, String recipient, UUID custodian) throws Exception {
    return new Attempt(
        order,
        JobOrderMoneyKind.HANDOVER,
        holderId(order),
        UUID.fromString(recipient),
        null,
        new BigDecimal(PAID),
        withdrawal(world.account(Account.CARTEL), custodian),
        new Counterparty(null, PAYEE));
  }

  private static JobOrderBankSelection withdrawal(UUID account, UUID custodian) {
    return new JobOrderBankSelection(
        JobOrderBankSelection.Type.WITHDRAWAL,
        null,
        account,
        custodian,
        null,
        null,
        true,
        null,
        null,
        null,
        JUSTIFICATION);
  }

  private static Map<String, Object> withdrawalBody(UUID account, UUID custodian) {
    return Map.of(
        "type",
        "WITHDRAWAL",
        "accountId",
        account,
        "custodianId",
        custodian,
        "paymentReported",
        true,
        "justification",
        JUSTIFICATION);
  }

  /** Submits the attempt as a Bank employee without the booking right, so it waits on a request. */
  private Submitted submit(Attempt attempt) {
    Jwt token = token(Actor.EMPLOYEE_VIEW);
    Submitted submitted =
        legacy.submit(attempt, new JwtAuthenticationToken(token, authorities.convert(token)));
    Objects.requireNonNull(submitted.requestId(), "The legacy attempt was booked directly");
    return submitted;
  }

  private void fundBank(Account account, UUID custodian) throws Exception {
    send(
            post("/api/v1/bank/deposits").with(as(Actor.ADMIN)),
            Map.of(
                "accountId", world.account(account), "holderId", custodian, "amount", BANK_FUNDS))
        .andExpect(status().isCreated());
  }

  private ResultActions replace(UUID order, Submitted attempt, Map<String, ?> terms)
      throws Exception {
    return send(post(REPLACEMENT, order, attempt.operationId()).with(writer()), terms);
  }

  private void assertFigures(UUID order, String held, String delivered, String fee, String state)
      throws Exception {
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holdings").value(held))
        .andExpect(jsonPath("$.netHandedOver").value(delivered))
        .andExpect(jsonPath("$.fees").value(fee));
    mvc.perform(get("/api/v1/orders/{id}", order).with(writer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(state));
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

  private UUID holderId(UUID order) throws Exception {
    return UUID.fromString(holder(order).path("id").asString());
  }

  private UUID fundedOrder(String target) throws Exception {
    UUID order =
        UUID.fromString(
            body(send(
                        post("/api/v1/orders/auec").with(writer()),
                        Map.of(
                            "responsibleOrgUnitId",
                            profit,
                            "requestingOrgUnitId",
                            world.pinned(Pin.OWN_STAFFEL),
                            "handle",
                            "Legacy attempt order",
                            "target",
                            target))
                    .andExpect(status().isCreated()))
                .path("id")
                .asString());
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
                world.user(Actor.EMPLOYEE_DEPOSIT)))
        .andExpect(status().isOk());
    return order;
  }

  private ResultActions money(UUID order) throws Exception {
    return mvc.perform(get(MONEY, order).with(writer()));
  }

  private ResultActions outcome(UUID order, Submitted attempt) throws Exception {
    return mvc.perform(
        get(MONEY + "/operations/{operation}", order, attempt.operationId()).with(writer()));
  }

  /** Reads the Bank request the operation's active attempt waits on. */
  private BankRequest request(UUID order, Submitted attempt) {
    entityManager.flush();
    UUID id =
        jdbc.queryForObject(
            "SELECT request_id FROM job_order_linked_money_attempt"
                + " WHERE order_id = ? AND operation_id = ? AND active",
            UUID.class,
            order,
            attempt.operationId());
    return request(Objects.requireNonNull(id));
  }

  private BankRequest request(UUID id) {
    entityManager.flush();
    Long version =
        jdbc.queryForObject(
            "SELECT version FROM bank_booking_request WHERE id = ?", Long.class, id);
    return new BankRequest(id, Objects.requireNonNull(version));
  }

  private ResultActions confirm(
      BankRequest request, Actor staff, UUID custodian, @Nullable UUID destination)
      throws Exception {
    var decision =
        new HashMap<String, Object>(
            Map.of(
                "version",
                request.version(),
                "holderId",
                custodian,
                "ownerApprovalConfirmed",
                true,
                "staffNote",
                "Approval checked"));
    if (destination != null) {
      decision.put("destinationHolderId", destination);
    }
    return send(post(STAFF_REQUESTS + "/confirm", request.id()).with(as(staff)), decision);
  }

  private ResultActions reject(BankRequest request) throws Exception {
    return send(
        post(STAFF_REQUESTS + "/reject", request.id()).with(as(Actor.MANAGEMENT)),
        Map.of("version", request.version(), "reason", "Not booked"));
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Map<String, ?> terms)
      throws Exception {
    return mvc.perform(
        request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(terms)));
  }

  private JsonNode body(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
  }

  /** Signs in as a rank-less member with the responsible unit's logistician grant. */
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
    return Jwt.withTokenValue("legacy-linked-attempt-test")
        .header("alg", "none")
        .subject(world.user(actor).toString())
        .claim("preferred_username", world.username(actor))
        .claims(SecondFactorClaims::attest)
        .build();
  }

  /**
   * A Bank request as staff decide it.
   *
   * @param id the request
   * @param version the version staff echo
   */
  private record BankRequest(UUID id, long version) {}
}
