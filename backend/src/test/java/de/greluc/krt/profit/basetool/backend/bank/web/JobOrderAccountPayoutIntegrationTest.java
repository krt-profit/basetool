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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Account;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Actor;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Holder;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Pin;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderCurrencyWipe;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * Exercises a payout from an order's Bank account position to a designated person through HTTP and
 * PostgreSQL: the Bank employee who confirms it picks the paying custodian, the KRT account bears
 * the fee, and the order books only the principal (REQ-ORDERS-069, -072, -073, -075).
 */
@SpringBootTest
@Transactional
class JobOrderAccountPayoutIntegrationTest {
  private static final String MONEY = "/api/v1/orders/{id}/money";
  private static final String STAFF_REQUESTS = "/api/v1/bank/requests";
  private static final String FEE_SETTING = "operation.transfer_fee_rate";
  private static final String FUNDED = "600000";
  private static final String PAID_OUT = "400000";
  private static final Instant WIPE_LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant WIPE_BEFORE = Instant.parse("1999-06-01T00:00:00Z");

  @Autowired private ConfigurableWebApplicationContext context;
  @Autowired private OrgUnitRepository units;
  @Autowired private CustomJwtGrantedAuthoritiesConverter authorities;
  @Autowired private SystemSettings settings;
  @Autowired private JsonMapper json;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private JobOrderCurrencyWipe currencyWipe;

  private BankAccessWorld world;
  private MockMvc mvc;
  private UUID profit;

  @BeforeEach
  void seed() {
    world = new BankAccessSeeder(context).seed();
    profit = units.findActiveProfitRootIds().getFirst();
    settings.putSettingValue(FEE_SETTING, "0.005");
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void payoutWaitsForTheConfirmerCustodianAndDebitsThePositionOnlyThePrincipal() throws Exception {
    UUID order = fundedOrder();
    UUID collection = world.account(Account.OWN_ORG_UNIT);
    long collectionBefore = accountBalance(collection);
    long cartelBefore = accountBalance(world.account(Account.CARTEL));
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    Map<String, Object> terms = payout(order, recipient);
    perform(post(MONEY + "/movements/preview", order).with(writer()), terms)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.rate").value("0.005"))
        .andExpect(jsonPath("$.sourceAfter").value("200000"))
        .andExpect(jsonPath("$.bank.disposition").value("PENDING"))
        .andExpect(jsonPath("$.bank.actualFee").value("2000"))
        .andExpect(jsonPath("$.bank.feeFunding").value("KRT"))
        .andExpect(jsonPath("$.bank.bankSourceDebit").value(PAID_OUT))
        .andExpect(jsonPath("$.bank.orderSourceCharge").value(PAID_OUT));

    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    var restated = new HashMap<>(terms);
    restated.put("rate", "0.01");
    move(order, restated).andExpect(status().isConflict());
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountHoldings[0].amount").value(FUNDED))
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value("200000"))
        .andExpect(jsonPath("$.netHandedOver").value("0"))
        .andExpect(jsonPath("$.replaceableOperationIds").isEmpty());

    confirm(pendingWithdrawal(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counterpartyUserId").value(world.user(Actor.MANAGEMENT).toString()))
        .andExpect(jsonPath("$.resultingTransactionId").isNotEmpty());

    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holders").isEmpty())
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("200000"))
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value("200000"))
        .andExpect(jsonPath("$.netHandedOver").value(PAID_OUT))
        .andExpect(jsonPath("$.fees").value("0"))
        .andExpect(jsonPath("$.accountReturns").isEmpty());
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("POSTED"))
        .andExpect(jsonPath("$.holderId").doesNotExist())
        .andExpect(jsonPath("$.fee").value("0"))
        .andExpect(jsonPath("$.actualFee").value("2000"))
        .andExpect(jsonPath("$.feeFunding").value("KRT"));
    assertThat(accountBalance(collection)).isEqualTo(collectionBefore - 400000);
    assertThat(accountBalance(world.account(Account.CARTEL))).isEqualTo(cartelBefore - 2000);

    entityManager.flush();
    assertThatThrownBy(() ->
            jdbc.update(
                "UPDATE job_order_money_operation SET fee = 1 WHERE order_id = ? AND operation_id ="
                    + " ?",
                order,
                operation(terms)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void rejectedPayoutToANamedPersonReleasesItsBindingAndOffersNoRepair() throws Exception {
    UUID order = fundedOrder();
    String recipient = designate(order, Map.of("name", "Accountless payee"));
    Map<String, Object> terms = payout(order, recipient);
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    JsonNode request = pendingWithdrawal();
    assertThat(request.path("counterpartyHandle").asString()).isEqualTo("Accountless payee");

    reject(request).andExpect(status().isOk());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("REJECTED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value(FUNDED))
        .andExpect(jsonPath("$.netHandedOver").value("0"))
        .andExpect(jsonPath("$.replaceableOperationIds").isEmpty());

    entityManager.flush();
    assertThatThrownBy(() ->
            jdbc.update(
                "UPDATE job_order_linked_money_attempt SET fee_funding = 'ORDER'"
                    + " WHERE order_id = ? AND operation_id = ?",
                order,
                operation(terms)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void cancellingTheOrderCancelsAWaitingPayout() throws Exception {
    UUID order = fundedOrder();
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    Map<String, Object> terms = payout(order, recipient);
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));

    JsonNode lifecycle =
        response(
            mvc.perform(get("/api/v1/orders/{id}", order).with(writer()))
                .andExpect(status().isOk()));
    perform(
            put("/api/v1/orders/{id}/status", order).with(writer()),
            Map.of("status", "CANCELLED", "version", lifecycle.path("lifecycleVersion").asLong()))
        .andExpect(status().isOk());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CANCELLED"));
    assertThat(linkedRequests("WITHDRAWAL", "CANCELLED")).hasSize(1);
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value(FUNDED));
  }

  @Test
  void aCurrencyWipeCancelsAWaitingPayoutAndBooksTheWholePositionAsShortage() throws Exception {
    UUID order = fundedOrder();
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    Map<String, Object> terms = payout(order, recipient);
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    entityManager.flush();
    Timestamp before = Timestamp.from(WIPE_BEFORE);
    jdbc.update(
        "UPDATE job_order_linked_money_attempt SET submitted_at = ? WHERE order_id = ?",
        before,
        order);
    jdbc.update(
        "UPDATE job_order_money_operation SET recorded_at = ? WHERE order_id = ?", before, order);
    entityManager.clear();

    JobOrderCurrencyWipe.Effect effect = currencyWipe.apply(WIPE_LIVE_AT, UUID.randomUUID(), "0.1");

    assertThat(effect.attemptsCancelled()).isOne();
    entityManager.flush();
    entityManager.clear();
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CANCELLED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shortages").value(FUNDED))
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value("0"));
  }

  @Test
  void aCurrencyWipeCancelsAPayoutWaitingSinceAfterTheLiveTimeAndBooksTheWholePosition()
      throws Exception {
    UUID order = fundedOrder();
    entityManager.flush();
    Timestamp before = Timestamp.from(WIPE_BEFORE);
    jdbc.update(
        "UPDATE job_order_linked_money_attempt SET submitted_at = ? WHERE order_id = ?",
        before,
        order);
    jdbc.update(
        "UPDATE job_order_money_operation SET recorded_at = ? WHERE order_id = ?", before, order);
    entityManager.clear();
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    Map<String, Object> terms = payout(order, recipient);
    move(order, terms).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WAITING"));
    entityManager.flush();
    entityManager.clear();

    JobOrderCurrencyWipe.Effect effect = currencyWipe.apply(WIPE_LIVE_AT, UUID.randomUUID(), "0.1");

    assertThat(effect.attemptsCancelled())
        .as("a waiting attempt on an account position goes whatever its submission time")
        .isOne();
    entityManager.flush();
    entityManager.clear();
    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CANCELLED"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shortages").value(FUNDED))
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value("0"));
  }

  @Test
  void aReversedPayoutKeepsTheDeliveryAndAsksForClarification() throws Exception {
    UUID order = fundedOrder();
    String recipient = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    Map<String, Object> terms = payout(order, recipient);
    move(order, terms).andExpect(status().isOk());
    JsonNode posted =
        response(
            confirm(pendingWithdrawal(), Actor.ADMIN, world.holder(Holder.EMPLOYEE_DEPOSIT_HOLDER))
                .andExpect(status().isOk()));

    perform(
            post(
                    "/api/v1/bank/transactions/{id}/reversal",
                    posted.path("resultingTransactionId").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of())
        .andExpect(status().isCreated());

    outcome(order, operation(terms))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CLARIFICATION"));
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netHandedOver").value(PAID_OUT))
        .andExpect(jsonPath("$.accountHoldings[0].amount").value("200000"));
  }

  @Test
  void onlyAPersonReceivesAPayoutAndOnlyABankAccountATransfer() throws Exception {
    UUID order = fundedOrder();
    String person = designate(order, Map.of("userId", world.user(Actor.MANAGEMENT)));
    String bankAccount =
        designate(order, Map.of("bankAccountId", world.account(Account.SPECIAL_SHARED)));

    move(order, payout(order, bankAccount)).andExpect(status().isBadRequest());
    var transfer = payout(order, person);
    transfer.put("kind", "PURPOSE_HANDOVER");
    transfer.put("rate", "0");
    transfer.put(
        "bank",
        Map.of("type", "TRANSFER", "accountOnly", true, "justification", "Transfer to a person"));
    move(order, transfer).andExpect(status().isBadRequest());
    var custody = payout(order, person);
    custody.put(
        "bank",
        Map.of("type", "HOLDER_TRANSFER", "accountOnly", true, "justification", "Change custody"));
    move(order, custody).andExpect(status().isBadRequest());
    var unreported = payout(order, person);
    unreported.put(
        "bank",
        Map.of("type", "WITHDRAWAL", "accountOnly", true, "justification", "Pay out later"));
    move(order, unreported).andExpect(status().isBadRequest());
    var stale = payout(order, person);
    stale.put("rate", "0.01");
    move(order, stale).andExpect(status().isConflict());

    assertThat(linkedRequests("WITHDRAWAL", "PENDING")).isEmpty();
    money(order)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountHoldings[0].availableAmount").value(FUNDED));
  }

  private UUID fundedOrder() throws Exception {
    JsonNode created =
        response(
            perform(
                    post("/api/v1/orders/auec").with(writer()),
                    Map.of(
                        "responsibleOrgUnitId",
                        profit,
                        "requestingOrgUnitId",
                        world.pinned(Pin.OWN_STAFFEL),
                        "handle",
                        "Account payout order",
                        "target",
                        "1000000"))
                .andExpect(status().isCreated()));
    UUID order = UUID.fromString(created.path("id").asString());
    perform(
            post(MONEY + "/provisions", order).with(writer()),
            Map.of(
                "operationId",
                UUID.randomUUID(),
                "amount",
                FUNDED,
                "holderVersion",
                0,
                "bankHandling",
                true,
                "bank",
                Map.of(
                    "type",
                    "AUTHORISATION",
                    "accountOnly",
                    true,
                    "accountId",
                    world.account(Account.OWN_ORG_UNIT),
                    "justification",
                    "Attribute existing funds to this order")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("WAITING"));
    List<JsonNode> authorisations = linkedRequests("AUTHORISATION", "PENDING");
    assertThat(authorisations).hasSize(1);
    confirm(authorisations.getFirst(), Actor.MANAGEMENT, null).andExpect(status().isOk());
    return order;
  }

  private String designate(UUID order, Map<String, ?> party) throws Exception {
    return response(
            perform(post(MONEY + "/recipients", order).with(writer()), party)
                .andExpect(status().isCreated()))
        .path("id")
        .asString();
  }

  private Map<String, Object> payout(UUID order, String recipient) throws Exception {
    JsonNode money = response(money(order).andExpect(status().isOk()));
    JsonNode position = money.path("accountHoldings").path(0);
    return new HashMap<>(
        Map.of(
            "operationId",
            UUID.randomUUID(),
            "kind",
            "HANDOVER",
            "sourceAccountHoldingId",
            position.path("id").asString(),
            "sourceVersion",
            position.path("version").asLong(),
            "targetVersion",
            money.path("targetVersion").asLong(),
            "recipientId",
            recipient,
            "amount",
            PAID_OUT,
            "rate",
            "0.005",
            "bankHandling",
            true,
            "bank",
            Map.of(
                "type",
                "WITHDRAWAL",
                "accountOnly",
                true,
                "paymentReported",
                true,
                "justification",
                "Pay out collected funds")));
  }

  private static UUID operation(Map<String, Object> terms) {
    return (UUID) terms.get("operationId");
  }

  private ResultActions move(UUID order, Map<String, ?> terms) throws Exception {
    return perform(post(MONEY + "/movements", order).with(writer()), terms);
  }

  private ResultActions money(UUID order) throws Exception {
    return mvc.perform(get(MONEY, order).with(writer()));
  }

  private ResultActions outcome(UUID order, UUID operation) throws Exception {
    return mvc.perform(get(MONEY + "/operations/{operation}", order, operation).with(writer()));
  }

  private JsonNode pendingWithdrawal() throws Exception {
    List<JsonNode> withdrawals = linkedRequests("WITHDRAWAL", "PENDING");
    assertThat(withdrawals).hasSize(1);
    return withdrawals.getFirst();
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

  private ResultActions confirm(JsonNode request, Actor staff, @Nullable UUID custodian)
      throws Exception {
    Map<String, Object> decision =
        new HashMap<>(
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
    return perform(
        post(STAFF_REQUESTS + "/{request}/confirm", request.path("id").asString()).with(as(staff)),
        decision);
  }

  private ResultActions reject(JsonNode request) throws Exception {
    return perform(
        post(STAFF_REQUESTS + "/{request}/reject", request.path("id").asString())
            .with(as(Actor.MANAGEMENT)),
        Map.of("version", request.path("version").asLong(), "reason", "Not paid out"));
  }

  private long accountBalance(UUID account) throws Exception {
    return response(
            mvc.perform(get("/api/v1/bank/accounts/{account}", account).with(as(Actor.ADMIN)))
                .andExpect(status().isOk()))
        .path("account")
        .path("balance")
        .asLong();
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, Map<String, ?> body)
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
    return Jwt.withTokenValue("order-account-payout-test")
        .header("alg", "none")
        .subject(world.user(actor).toString())
        .claim("preferred_username", world.username(actor))
        .claims(SecondFactorClaims::attest)
        .build();
  }
}
