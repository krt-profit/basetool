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

package de.greluc.krt.profit.basetool.backend.refinery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pins the refinery module's externally visible contract: each order command records its audit
 * event in the command's transaction (REQ-AUDIT-001), every per-order and on-behalf entry point
 * refuses a caller outside the order's org unit (REQ-ORG-011), and only the owner and a Logistician
 * of the order's unit write the order, as the list's {@code canEdit} says (REQ-REFINERY-019).
 */
@SpringBootTest
@Transactional
class RefineryModuleContractTest {

  private static final String ORDERS = "/api/v1/refinery-orders";

  private static final String MEMBER = "ROLE_KRT_MEMBER";

  private static final String LOGISTICIAN = "ROLE_LOGISTICIAN";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private OrgUnitMembershipRepository orgUnitMembershipRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;

  private Squadron home;

  private Squadron foreign;

  private User owner;

  private User outsider;

  private Location refinery;

  private Material ore;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String tag = UUID.randomUUID().toString().substring(0, 6);
    home = OrgUnitFixtures.persistedSquadron(squadronRepository, "RefHome-" + tag, "R" + tag, null);
    foreign =
        OrgUnitFixtures.persistedSquadron(squadronRepository, "RefForeign-" + tag, "Q" + tag, null);
    owner = member("ref-owner", home);
    outsider = member("ref-outsider", foreign);

    City city = new City();
    city.setName("Refinery City " + tag);
    city.setHasRefineryTerminal(true);
    city = cityRepository.save(city);
    refinery = TestPlaces.onOwnObject(new Location(), jdbc);
    refinery.setName("Refinery " + tag);
    refinery.setCity(city);
    refinery = locationRepository.save(refinery);

    ore = new Material();
    ore.setName("Contract Ore " + tag);
    ore.setType(MaterialType.RAW);
    ore.setQuantityType(QuantityType.SCU);
    ore = materialRepository.save(ore);
  }

  @Test
  void createUpdateAndCancelEachRecordTheirAuditEvent() throws Exception {
    JsonNode created = create();
    UUID id = UUID.fromString(created.get("id").asString());
    assertThat(events(id)).containsExactly("REFINERY_ORDER_CREATED");

    mockMvc
        .perform(
            put(ORDERS + "/" + id)
                .with(as(owner, MEMBER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(created.get("gameDataVersion").asLong(), 120)))
        .andExpect(status().isOk());
    assertThat(events(id)).containsExactly("REFINERY_ORDER_CREATED", "REFINERY_ORDER_UPDATED");

    mockMvc.perform(delete(ORDERS + "/" + id).with(as(owner, MEMBER))).andExpect(status().isOk());
    assertThat(events(id))
        .containsExactly(
            "REFINERY_ORDER_CREATED", "REFINERY_ORDER_UPDATED", "REFINERY_ORDER_CANCELED");
  }

  @Test
  void aForeignMemberIsRefusedOnEveryPerOrderEntryPoint() throws Exception {
    JsonNode created = create();
    RequestPostProcessor caller = as(outsider, MEMBER);

    mockMvc
        .perform(get(ORDERS + "/" + created.get("id").asString()).with(caller))
        .andExpect(status().isForbidden());
    assertEveryWriteIsRefused(created, caller);
  }

  @Test
  void aPlainMemberOfTheOrdersUnitReadsItButMayNotWriteIt() throws Exception {
    JsonNode created = create();
    String id = created.get("id").asString();
    RequestPostProcessor caller = as(member("ref-colleague", home), MEMBER);

    mockMvc.perform(get(ORDERS + "/" + id).with(caller)).andExpect(status().isOk());
    assertThat(listedCanEdit(id, caller)).isFalse();
    assertEveryWriteIsRefused(created, caller);
  }

  @Test
  void theOwnerAndALogisticianOfTheOrdersUnitListItEditable() throws Exception {
    String id = create().get("id").asString();

    assertThat(listedCanEdit(id, as(owner, MEMBER))).isTrue();
    assertThat(listedCanEdit(id, asLogistician(member("ref-logistician", home), home))).isTrue();
  }

  @Test
  void aLogisticianOfAnotherUnitListsTheOrderReadOnly() throws Exception {
    String id = create().get("id").asString();

    assertThat(listedCanEdit(id, asLogistician(member("ref-colleague", home), foreign))).isFalse();
  }

  @Test
  void aForeignLogisticianIsRefusedOnEveryOnBehalfEntryPoint() throws Exception {
    JsonNode created = create();
    String id = created.get("id").asString();
    String user = ORDERS + "/users/" + owner.getId();
    RequestPostProcessor caller = as(outsider, MEMBER, LOGISTICIAN);

    mockMvc.perform(get(user).with(caller)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(user).with(caller).contentType(MediaType.APPLICATION_JSON).content(body(null, 60)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(user + "/" + id)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(created.get("gameDataVersion").asLong(), 90)))
        .andExpect(status().isForbidden());
    mockMvc.perform(delete(user + "/" + id).with(caller)).andExpect(status().isForbidden());
  }

  @Test
  void theOwnerReadsTheOrder() throws Exception {
    JsonNode created = create();
    mockMvc
        .perform(get(ORDERS + "/" + created.get("id").asString()).with(as(owner, MEMBER)))
        .andExpect(status().isOk());
  }

  private JsonNode create() throws Exception {
    String response =
        mockMvc
            .perform(
                post(ORDERS)
                    .with(as(owner, MEMBER))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body(null, 60)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    entityManager.flush();
    return objectMapper.readTree(response);
  }

  private void assertEveryWriteIsRefused(JsonNode created, RequestPostProcessor caller)
      throws Exception {
    String order = ORDERS + "/" + created.get("id").asString();
    mockMvc
        .perform(
            put(order)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(created.get("gameDataVersion").asLong(), 90)))
        .andExpect(status().isForbidden());
    mockMvc.perform(delete(order).with(caller)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(order + "/store")
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(storeBody()))
        .andExpect(status().isForbidden());
  }

  private boolean listedCanEdit(String id, RequestPostProcessor caller) throws Exception {
    String response =
        mockMvc
            .perform(get(ORDERS + "/all").with(caller))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    for (JsonNode row : objectMapper.readTree(response).get("content")) {
      if (row.get("id").asString().equals(id)) {
        return row.get("canEdit").asBoolean();
      }
    }
    throw new AssertionError("the caller's order list does not hold order " + id);
  }

  private String body(Long gameDataVersion, long durationMinutes) {
    return """
    {"location":{"id":"%s","name":"%s"},"durationMinutes":%d,%s
     "goods":[{"inputMaterial":{"id":"%s","name":"%s","type":"RAW"},
               "inputQuantity":10,"outputQuantity":5}]}
    """
        .formatted(
            refinery.getId(),
            refinery.getName(),
            durationMinutes,
            gameDataVersion == null
                ? ""
                : "\"parts\":[\"GAME_DATA\"],\"gameDataVersion\":" + gameDataVersion + ",",
            ore.getId(),
            ore.getName());
  }

  private String storeBody() {
    return """
    {"items":[{"materialId":"%s","locationId":"%s","quality":500,"amount":1.0}]}
    """
        .formatted(ore.getId(), refinery.getId());
  }

  private List<String> events(UUID id) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT event_type FROM audit_event WHERE subject_id = ? ORDER BY occurred_at, event_type",
        String.class,
        id);
  }

  private User member(String username, Squadron unit) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username + "-" + UUID.randomUUID().toString().substring(0, 6));
    user.addRole(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow());
    user = userRepository.save(user);
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(user.getId(), unit.getId()));
    membership.setUser(user);
    membership.setJoinedAt(Instant.now());
    orgUnitMembershipRepository.save(membership);
    return user;
  }

  private static RequestPostProcessor asLogistician(User user, Squadron unit) {
    return as(
        user,
        List.of(
            new SimpleGrantedAuthority(MEMBER),
            new SimpleGrantedAuthority(LOGISTICIAN),
            new OrgUnitContextualAuthority(Roles.LOGISTICIAN, unit.getId())));
  }

  private static RequestPostProcessor as(User user, String... authorities) {
    return as(
        user,
        Arrays.stream(authorities).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList());
  }

  private static RequestPostProcessor as(User user, List<GrantedAuthority> authorities) {
    return jwt().jwt(builder -> builder.subject(user.getId().toString())).authorities(authorities);
  }
}
