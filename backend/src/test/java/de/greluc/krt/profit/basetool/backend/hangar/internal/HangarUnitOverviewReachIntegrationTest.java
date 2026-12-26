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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Bereich;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Organisationsleitung;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Covers whose ships the unit overview counts for each seat in the organization, over HTTP and from
 * stored memberships (REQ-HANGAR-003). Every unit holds ships of a type of its own.
 */
@SpringBootTest
@Transactional
class HangarUnitOverviewReachIntegrationTest {

  private static final String STAFFEL = "Staffel";
  private static final String COMMAND = "Command";
  private static final String SUBORDINATE = "Subordinate";
  private static final String FOREIGN = "Foreign";
  private static final String NO_UNIT = "Nobody";

  @Autowired private WebApplicationContext context;
  @Autowired private OrgUnitRepository orgUnits;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private EntityManager entityManager;

  private final String tag = "Reach" + UUID.randomUUID().toString().substring(0, 8);
  private MockMvc mockMvc;
  private HangarFixtures hangar;
  private User member;
  private User areaLead;
  private User leader;
  private User admin;
  private OrgUnit staffel;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    hangar = HangarFixtures.of(context).withTag(tag);
    OrgUnit leadership = unit(new Organisationsleitung(), "Leadership", null);
    OrgUnit area = unit(new Bereich(), "Area", leadership);
    OrgUnit foreignArea = unit(new Bereich(), "ForeignArea", leadership);
    staffel = unit(new Squadron(), STAFFEL, area);
    OrgUnit command = unit(new SpecialCommand(), COMMAND, area);
    ship(STAFFEL, staffel);
    ship(COMMAND, command);
    ship(SUBORDINATE, unit(new Squadron(), SUBORDINATE, area));
    ship(FOREIGN, unit(new Squadron(), FOREIGN, foreignArea));
    ship(NO_UNIT, null);

    member = hangar.member("member");
    seat(member, staffel, MembershipRole.MEMBER);
    seat(member, command, MembershipRole.MEMBER);
    areaLead = hangar.member("areaLead");
    seat(areaLead, area, MembershipRole.BEREICHSLEITER);
    leader = hangar.member("leader");
    seat(leader, leadership, MembershipRole.OL_MEMBER);
    admin = hangar.user("admin");
    entityManager.flush();
    entityManager.clear();
  }

  @Test
  void aMember_countsTheShipsOfEveryUnitTheyBelongTo() throws Exception {
    assertThat(countedFor(member, null)).containsExactlyInAnyOrder(STAFFEL, COMMAND);
  }

  @Test
  void anAreaLead_countsTheShipsOfTheUnitsBelowTheArea() throws Exception {
    assertThat(countedFor(areaLead, null)).containsExactlyInAnyOrder(STAFFEL, COMMAND, SUBORDINATE);
  }

  @Test
  void aLeadershipMember_countsEveryShip_thoseOfNoUnitIncluded() throws Exception {
    assertThat(countedFor(leader, null))
        .containsExactlyInAnyOrder(STAFFEL, COMMAND, SUBORDINATE, FOREIGN, NO_UNIT);
  }

  @Test
  void aPinnedUnit_isTheOnlyOneCounted_whoeverPinsIt() throws Exception {
    for (User caller : List.of(member, areaLead, leader, admin)) {
      assertThat(countedFor(caller, staffel)).as(caller.getUsername()).containsExactly(STAFFEL);
    }
  }

  private List<String> countedFor(@NotNull User caller, @Nullable OrgUnit pinned) throws Exception {
    MockHttpServletRequestBuilder request =
        get("/api/v1/hangar/squadron-overview")
            .param("search", tag)
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.getId().toString()))
                    .authorities(
                        new SimpleGrantedAuthority(
                            Roles.ROLE_PREFIX + (caller == admin ? Roles.ADMIN : Roles.KRT_MEMBER)),
                        new SimpleGrantedAuthority(Permissions.HANGAR_READ)));
    if (pinned != null) {
      request.header(RequestScopeResolver.ACTIVE_ORG_UNIT_HEADER, pinned.getId().toString());
    }
    String body =
        mockMvc
            .perform(request)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    List<String> types = JsonPath.read(body, "$.content[?(@.count == 1)].shipType.name");
    return types.stream().map(name -> name.substring(tag.length() + 1)).toList();
  }

  private void ship(@NotNull String type, @Nullable OrgUnit unit) {
    hangar.ship(
        hangar.user("owner" + type),
        hangar.shipType(type, true),
        ship -> ship.setOwningOrgUnit(unit));
  }

  private void seat(@NotNull User user, @NotNull OrgUnit unit, @NotNull MembershipRole role) {
    OrgUnitFixtures.persistedMembership(memberships, user, unit.getId(), role);
  }

  private OrgUnit unit(@NotNull OrgUnit unit, @NotNull String name, @Nullable OrgUnit parent) {
    unit.setName(tag + " " + name);
    unit.setShorthand(tag + name);
    unit.setParent(parent);
    return orgUnits.saveAndFlush(unit);
  }
}
