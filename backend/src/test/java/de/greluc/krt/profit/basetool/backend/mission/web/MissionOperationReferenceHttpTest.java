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

package de.greluc.krt.profit.basetool.backend.mission.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.operation.internal.Operation;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationRepository;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationStatus;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * HTTP regression tests of the operation a mission names (REQ-MISSION-034): a member of another
 * unit who reads a public mission but may not open its operation gets the operation's id and name
 * and nothing else of it, in the detail and in the list row, and an admin gets the same two keys.
 */
@SpringBootTest
@Transactional
class MissionOperationReferenceHttpTest {

  private static final String MISSIONS = "/api/v1/missions";

  private static final String OPERATIONS = "/api/v1/operations/{id}";

  @Autowired private WebApplicationContext context;

  @Autowired private UserRepository userRepository;

  @Autowired private SquadronRepository squadronRepository;

  @Autowired private OrgUnitMembershipRepository orgUnitMembershipRepository;

  @Autowired private OperationRepository operationRepository;

  @Autowired private MissionRepository missionRepository;

  @Autowired private ObjectMapper objectMapper;

  private MockMvc mockMvc;

  private String tag;

  private Operation operation;

  private Mission mission;

  private RequestPostProcessor foreignMember;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    tag = UUID.randomUUID().toString().substring(0, 8);
    Squadron owner =
        OrgUnitFixtures.persistedSquadron(squadronRepository, "RefOwner-" + tag, "RO" + tag, null);
    Squadron foreign =
        OrgUnitFixtures.persistedSquadron(
            squadronRepository, "RefForeign-" + tag, "RF" + tag, null);

    operation = new Operation();
    operation.setName("Ref Op " + tag);
    operation.setDescription("Ref description " + tag);
    operation.setStatus(OperationStatus.ACTIVE);
    operation.setOwningOrgUnit(owner);
    operation = operationRepository.saveAndFlush(operation);

    mission = new Mission();
    mission.setName("Ref Mission " + tag);
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    mission.setOwningOrgUnit(owner);
    mission.setOperationId(operation.getId());
    mission = missionRepository.saveAndFlush(mission);

    foreignMember = as(user("ref-reader", foreign), "ROLE_KRT_MEMBER");
  }

  @Test
  void aForeignMemberWhoMayNotOpenTheOperationReadsOnlyItsIdAndNameInTheDetail() throws Exception {
    mockMvc
        .perform(get(OPERATIONS, operation.getId()).with(foreignMember))
        .andExpect(status().isForbidden());

    JsonNode detail = read(get(MISSIONS + "/{id}", mission.getId()), foreignMember);

    assertNamesOnlyTheOperation(detail.path("operation"));
  }

  @Test
  void aForeignMemberWhoMayNotOpenTheOperationReadsOnlyItsIdAndNameInTheListRow() throws Exception {
    JsonNode rows =
        read(get(MISSIONS).param("q", "Ref Mission " + tag), foreignMember).path("content");

    assertThat(rows.size()).isEqualTo(1);
    assertNamesOnlyTheOperation(rows.get(0).path("operation"));
  }

  @Test
  void anAdminReadsOnlyTheOperationsIdAndNameInTheDetailToo() throws Exception {
    RequestPostProcessor admin = as(user("ref-admin", null), "ROLE_ADMIN", "ROLE_KRT_MEMBER");

    JsonNode detail = read(get(MISSIONS + "/{id}", mission.getId()), admin);

    assertNamesOnlyTheOperation(detail.path("operation"));
  }

  /**
   * Asserts that a mission's {@code operation} object holds the operation's id and name and no
   * other key.
   *
   * @param named the {@code operation} node of a mission response
   */
  private void assertNamesOnlyTheOperation(JsonNode named) {
    assertThat(named.isObject()).as("the mission names its operation").isTrue();
    assertThat(named.propertyNames()).containsExactlyInAnyOrder("id", "name");
    assertThat(named.get("id").asString()).isEqualTo(operation.getId().toString());
    assertThat(named.get("name").asString()).isEqualTo(operation.getName());
  }

  /**
   * Performs a read that must succeed and parses its body.
   *
   * @param request the request
   * @param caller the caller
   * @return the response body
   * @throws Exception if the request fails
   */
  private JsonNode read(MockHttpServletRequestBuilder request, RequestPostProcessor caller)
      throws Exception {
    String body =
        mockMvc
            .perform(request.with(caller))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body);
  }

  /**
   * Persists a user, a member of the given unit when one is given.
   *
   * @param username the username prefix
   * @param unit the unit the user joins, or {@code null} for none
   * @return the persisted user
   */
  private User user(String username, @Nullable Squadron unit) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username + "-" + tag);
    user = userRepository.save(user);
    if (unit != null) {
      OrgUnitMembership membership = new OrgUnitMembership();
      membership.setId(new OrgUnitMembershipId(user.getId(), unit.getId()));
      membership.setUser(user);
      membership.setJoinedAt(Instant.now());
      orgUnitMembershipRepository.save(membership);
    }
    return user;
  }

  private static RequestPostProcessor as(User user, String... authorities) {
    return jwt()
        .jwt(builder -> builder.subject(user.getId().toString()))
        .authorities(
            Arrays.stream(authorities).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList());
  }
}
