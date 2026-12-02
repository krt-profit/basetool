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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Account;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Actor;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Holder;
import de.greluc.krt.profit.basetool.backend.bank.web.BankAccessMatrix.Pin;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * Verifies that the depositor of a Kartellbank deposit to an aUEC order becomes an assignee only
 * once the Bank posts it, and once (REQ-ORDERS-080).
 */
@SpringBootTest
@Transactional
class JobOrderBankDepositAssigneeIntegrationTest {
  private static final String MONEY = "/api/v1/orders/{id}/money";
  private static final String OWN_REQUESTS = "/api/v1/bank/org-units/requests";
  private static final String STAFF_REQUESTS = "/api/v1/bank/requests";
  private static final String AUTO_ADDED = "JOB_ORDER_ASSIGNEE_AUTO_ADDED";

  @Autowired private ConfigurableWebApplicationContext context;
  @Autowired private OrgUnitRepository units;
  @Autowired private SquadronRepository squadrons;
  @Autowired private UserRepository users;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private CustomJwtGrantedAuthoritiesConverter authorities;
  @Autowired private SystemSettings settings;
  @Autowired private JsonMapper json;

  private BankAccessWorld world;
  private MockMvc mvc;
  private UUID profit;
  private Squadron staffel;
  private User depositor;

  @BeforeEach
  void seed() {
    world = new BankAccessSeeder(context).seed();
    profit = units.findActiveProfitRootIds().getFirst();
    settings.putSettingValue("operation.transfer_fee_rate", "0.005");
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String tag = UUID.randomUUID().toString();
    staffel =
        OrgUnitFixtures.persistedSquadron(
            squadrons,
            "Depositor staffel " + tag,
            "DS" + tag,
            units.findById(profit).orElseThrow());
    depositor = new User();
    depositor.setId(UUID.randomUUID());
    depositor.setUsername("order-depositor-" + tag);
    depositor = users.saveAndFlush(depositor);
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(depositor.getId(), staffel.getId()));
    membership.setUser(depositor);
    membership.setKind(staffel.getKind());
    membership.setJoinedAt(Instant.now());
    memberships.saveAndFlush(membership);
  }

  @Test
  void aPostedDepositMakesItsDepositorAnAssigneeOnceAndBringsTheirStaffel() throws Exception {
    UUID order = createOrder();
    UUID custodian = world.holder(Holder.MANAGEMENT_HOLDER);
    provide(order, deposit(custodian, 0)).andExpect(status().isOk());

    assertThat(assigneeIds(order)).doesNotContain(depositor.getId().toString());
    confirm(pendingDeposit(), custodian).andExpect(status().isOk());
    assertThat(assigneeIds(order)).containsOnlyOnce(depositor.getId().toString());

    provide(order, deposit(custodian, holderVersion(order))).andExpect(status().isOk());
    confirm(pendingDeposit(), custodian).andExpect(status().isOk());

    assertThat(assigneeIds(order)).containsOnlyOnce(depositor.getId().toString());
    List<JsonNode> added = audit(AUTO_ADDED, order);
    assertThat(added).hasSize(1);
    assertThat(added.getFirst().path("targetUserId").asString())
        .isEqualTo(depositor.getId().toString());
    assertThat(added.getFirst().path("details").asString()).contains("cause=BANK_DEPOSIT");
    mvc.perform(get("/api/v1/orders/{id}/participations", order).with(writer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations.length()").value(1))
        .andExpect(jsonPath("$.participations[0].unit.orgUnitId").value(staffel.getId().toString()))
        .andExpect(jsonPath("$.participations[0].active").value(true));
  }

  @Test
  void aRejectedDepositAssignsNobody() throws Exception {
    UUID order = createOrder();
    provide(order, deposit(world.holder(Holder.MANAGEMENT_HOLDER), 0)).andExpect(status().isOk());

    JsonNode request = pendingDeposit();
    send(
            post(STAFF_REQUESTS + "/{request}/reject", request.path("id").asString())
                .with(as(Actor.MANAGEMENT)),
            Map.of("version", request.path("version").asLong(), "reason", "No payment arrived"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));

    assertThat(assigneeIds(order)).isEmpty();
    assertThat(audit(AUTO_ADDED, order)).isEmpty();
    mvc.perform(get("/api/v1/orders/{id}/participations", order).with(writer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations").isEmpty());
  }

  private Map<String, ?> deposit(UUID custodian, long holderVersion) {
    return Map.of(
        "operationId",
        UUID.randomUUID(),
        "amount",
        "600000",
        "bankHandling",
        true,
        "holderVersion",
        holderVersion,
        "holderUserId",
        world.user(Actor.MANAGEMENT),
        "bank",
        Map.of(
            "type",
            "DEPOSIT",
            "accountId",
            world.account(Account.OWN_ORG_UNIT),
            "custodianId",
            custodian,
            "counterpartyUserId",
            depositor.getId(),
            "paymentReported",
            true));
  }

  private long holderVersion(UUID order) throws Exception {
    return body(mvc.perform(get(MONEY, order).with(writer())).andExpect(status().isOk()))
        .path("holders")
        .get(0)
        .path("version")
        .asLong();
  }

  private List<String> assigneeIds(UUID order) throws Exception {
    JsonNode found =
        body(
            mvc.perform(get("/api/v1/orders/{id}", order).with(writer()))
                .andExpect(status().isOk()));
    List<String> ids = new ArrayList<>();
    found.path("assignees").forEach(entry -> ids.add(entry.path("user").path("id").asString()));
    return ids;
  }

  private List<JsonNode> audit(String eventType, UUID order) throws Exception {
    JsonNode page =
        body(
            mvc.perform(
                    get("/api/v1/audit/JOB_ORDER")
                        .param("eventType", eventType)
                        .param("size", "100")
                        .with(
                            jwt()
                                .jwt(token(Actor.ADMIN))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk()));
    List<JsonNode> events = new ArrayList<>();
    page.path("content")
        .forEach(event -> {
          if (order.toString().equals(event.path("subjectId").asString())) {
            events.add(event);
          }
        });
    return events;
  }

  private JsonNode pendingDeposit() throws Exception {
    JsonNode requests =
        body(mvc.perform(get(OWN_REQUESTS).with(writer())).andExpect(status().isOk()));
    for (JsonNode request : requests) {
      if ("AUEC_ORDER".equals(request.path("purposeKind").asString())
          && "DEPOSIT".equals(request.path("type").asString())
          && "PENDING".equals(request.path("status").asString())) {
        return request;
      }
    }
    throw new AssertionError("No pending linked deposit was raised");
  }

  private ResultActions confirm(JsonNode request, UUID custodian) throws Exception {
    return send(
        post(STAFF_REQUESTS + "/{request}/confirm", request.path("id").asString())
            .with(as(Actor.MANAGEMENT)),
        Map.of(
            "holderId",
            custodian,
            "version",
            request.path("version").asLong(),
            "ownerApprovalConfirmed",
            true,
            "staffNote",
            "Approval checked"));
  }

  private ResultActions provide(UUID order, Map<String, ?> terms) throws Exception {
    return send(post(MONEY + "/provisions", order).with(writer()), terms);
  }

  private UUID createOrder() throws Exception {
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
                        "Depositor order",
                        "target",
                        "8000000"))
                .andExpect(status().isCreated()));
    return UUID.fromString(created.path("id").asString());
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
    return Jwt.withTokenValue("order-depositor-test")
        .header("alg", "none")
        .subject(world.user(actor).toString())
        .claim("preferred_username", world.username(actor))
        .claims(SecondFactorClaims::attest)
        .build();
  }
}
