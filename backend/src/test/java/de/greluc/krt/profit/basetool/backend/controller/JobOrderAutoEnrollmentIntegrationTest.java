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

package de.greluc.krt.profit.basetool.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Department;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgHierarchyService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Verifies the automatic enrollments of REQ-ORDERS-080 that a responsible-unit writer and a money
 * commitment trigger, through the public HTTP API.
 */
@SpringBootTest
@Transactional
class JobOrderAutoEnrollmentIntegrationTest {
  private static final String AUTO_ENROLLED = "JOB_ORDER_PARTICIPATION_AUTO_ENROLLED";
  private static final String AUTO_ADDED = "JOB_ORDER_ASSIGNEE_AUTO_ADDED";

  @Autowired private WebApplicationContext context;
  @Autowired private OrgHierarchyService hierarchy;
  @Autowired private OrgUnitRepository units;
  @Autowired private SquadronRepository squadrons;
  @Autowired private UserRepository users;
  @Autowired private OrgUnitMembershipRepository memberships;

  private MockMvc mvc;
  private OrgUnit responsible;
  private OrgUnit requester;
  private Squadron first;
  private User writer;
  private User single;
  private User ambiguous;

  @BeforeEach
  void seed() {
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String tag = UUID.randomUUID().toString();
    List<UUID> roots = units.findActiveProfitRootIds();
    OrgUnit profit =
        roots.isEmpty()
            ? hierarchy.createBereich(
                "Auto profit " + tag, "AP" + tag, null, null, Department.PROFIT)
            : units.findById(roots.getFirst()).orElseThrow();
    SpecialCommand command = new SpecialCommand();
    command.setName("Auto processor " + tag);
    command.setShorthand("AProc" + tag);
    command.setParent(profit);
    responsible = units.saveAndFlush(command);
    requester =
        OrgUnitFixtures.persistedSquadron(squadrons, "Auto customer " + tag, "AC" + tag, null);
    first = OrgUnitFixtures.persistedSquadron(squadrons, "Auto first " + tag, "AF" + tag, profit);
    Squadron second =
        OrgUnitFixtures.persistedSquadron(squadrons, "Auto second " + tag, "AS" + tag, profit);
    writer = user("auto-writer-" + tag);
    single = user("auto-single-" + tag);
    join(single, first);
    join(single, requester);
    ambiguous = user("auto-ambiguous-" + tag);
    join(ambiguous, first);
    join(ambiguous, second);
  }

  @Test
  void anAssigneeOfOneEligibleStaffelBringsItIntoTheSupportOnce() throws Exception {
    String order = createMoneyOrder();

    as(post(order + "/assignees/" + single.getId()), writer).andExpect(status().isOk());
    as(post(order + "/assignees/" + single.getId()), writer).andExpect(status().isOk());

    as(get(order + "/participations"), writer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations.length()").value(1))
        .andExpect(jsonPath("$.participations[0].unit.orgUnitId").value(first.getId().toString()))
        .andExpect(jsonPath("$.participations[0].active").value(true));
    String events = audit(AUTO_ENROLLED, order);
    assertCount(events, 1);
    assertThat(JsonPath.<String>read(events, "$[0].targetUserId"))
        .isEqualTo(single.getId().toString());
    assertThat(JsonPath.<String>read(events, "$[0].details"))
        .contains("claimingOrgUnit=" + first.getId());
  }

  @Test
  void anAssigneeOfSeveralEligibleStaffelnLeavesTheSupportAsItIs() throws Exception {
    String order = createMoneyOrder();

    as(post(order + "/assignees/" + ambiguous.getId()), writer).andExpect(status().isOk());

    as(get(order + "/participations"), writer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations").isEmpty());
    assertCount(audit(AUTO_ENROLLED, order), 0);
  }

  @Test
  void aStaffelAlreadySupportingTheOrderIsNotEnrolledAgain() throws Exception {
    String order = createMoneyOrder();
    as(put(order + "/participations/" + first.getId()), writer).andExpect(status().isNoContent());

    as(post(order + "/assignees/" + single.getId()), writer).andExpect(status().isOk());

    as(get(order + "/participations"), writer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations.length()").value(1))
        .andExpect(jsonPath("$.participations[0].active").value(true));
    assertCount(audit(AUTO_ENROLLED, order), 0);
  }

  @Test
  void recordingAMoneyCommitmentMakesTheRecorderAnAssigneeOnce() throws Exception {
    String order = createMoneyOrder();
    String commitment = order + "/participations/" + responsible.getId() + "/money-commitment";

    as(
            put(commitment)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":\"6000000\"}"),
            single)
        .andExpect(status().isNoContent());
    String current =
        as(get(order + "/participations"), single)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String revised =
        """
        {"amount":"8000000","commitmentId":"%s","version":%s}
        """
            .formatted(
                JsonPath.<String>read(current, "$.moneyCommitments[0].id"),
                JsonPath.<Number>read(current, "$.moneyCommitments[0].version"));
    as(put(commitment).contentType(MediaType.APPLICATION_JSON).content(revised), single)
        .andExpect(status().isNoContent());

    as(get(order), writer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assignees.length()").value(1))
        .andExpect(jsonPath("$.assignees[0].user.id").value(single.getId().toString()));
    String added = audit(AUTO_ADDED, order);
    assertCount(added, 1);
    assertThat(JsonPath.<String>read(added, "$[0].targetUserId"))
        .isEqualTo(single.getId().toString());
    assertThat(JsonPath.<String>read(added, "$[0].details"))
        .contains("cause=MONEY_COMMITMENT")
        .contains("external=true");
    as(get(order + "/participations"), writer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.participations.length()").value(1))
        .andExpect(jsonPath("$.participations[0].unit.orgUnitId").value(first.getId().toString()));
    assertCount(audit(AUTO_ENROLLED, order), 1);
  }

  private String createMoneyOrder() throws Exception {
    String body =
        as(
                post("/api/v1/orders/auec")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"responsibleOrgUnitId":"%s","requestingOrgUnitId":"%s",
                         "handle":"Auto enrollment witness","target":"10000000"}
                        """
                            .formatted(responsible.getId(), requester.getId())),
                writer)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return "/api/v1/orders/" + JsonPath.read(body, "$.id");
  }

  private String audit(String eventType, String orderPath) throws Exception {
    String orderId = orderPath.substring(orderPath.lastIndexOf('/') + 1);
    String body =
        as(
                get("/api/v1/audit/JOB_ORDER").param("eventType", eventType).param("size", "100"),
                writer)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.parse(body).read("$.content[?(@.subjectId == '" + orderId + "')]").toString();
  }

  private static void assertCount(String events, int expected) {
    assertThat(JsonPath.<List<?>>read(events, "$")).hasSize(expected);
  }

  private User user(String username) {
    User created = new User();
    created.setId(UUID.randomUUID());
    created.setUsername(username);
    return users.saveAndFlush(created);
  }

  private void join(User member, OrgUnit unit) {
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(member.getId(), unit.getId()));
    membership.setUser(member);
    membership.setKind(unit.getKind());
    membership.setJoinedAt(Instant.now());
    memberships.saveAndFlush(membership);
  }

  private ResultActions as(MockHttpServletRequestBuilder request, User caller) throws Exception {
    return mvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.getId().toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .accept(MediaType.APPLICATION_JSON));
  }
}
