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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * The administrator's concept-ship override end to end (REQ-P4K-081, REQ-P4K-086): an admin marks a
 * ship type a concept ship and the pickers drop it, the override carries a counter of its own, each
 * change records its events, and no other role reaches the endpoint.
 */
@SpringBootTest
@Transactional
class ShipTypeConceptOverrideControllerTest {

  private static final String PATH = "/api/v1/ship-types/{id}/concept-override";

  private static final String TAG =
      "ConceptOverride" + UUID.randomUUID().toString().substring(0, 8);

  private static final String OVERRIDE_CHANGED = "CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED";

  private static final String MARK_CHANGED = "CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED";

  @Autowired private WebApplicationContext context;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private ShipType javelin;
  private UUID adminId;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    User admin = new User();
    admin.setId(UUID.randomUUID());
    admin.setUsername("concept-admin-" + UUID.randomUUID());
    adminId = userRepository.saveAndFlush(admin).getId();
    javelin = new ShipType();
    javelin.setName(TAG + " Javelin");
    javelin.setP4kUuid(UUID.randomUUID());
    javelin = shipTypeRepository.saveAndFlush(javelin);
  }

  @Test
  void anAdminMarksATypeAConceptShip_thePickersDropIt_andBothChangesAreRecorded() throws Exception {
    change(admin(), "CONCEPT_SHIP", 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(javelin.getId().toString()))
        .andExpect(jsonPath("$.typeStatus").value("CONCEPT_SHIP"))
        .andExpect(jsonPath("$.conceptOverride.state").value("CONCEPT_SHIP"))
        .andExpect(jsonPath("$.conceptOverride.version").value(1))
        .andExpect(jsonPath("$.conceptOverride.contradictsSources").value(true));

    mockMvc
        .perform(get("/api/v1/ship-types").param("query", TAG).with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(0));
    mockMvc
        .perform(
            get("/api/v1/ship-types")
                .param("query", TAG)
                .param("includeHidden", "true")
                .with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].typeStatus").value("CONCEPT_SHIP"));
    assertThat(shipTypeRepository.findOffered(PageRequest.of(0, 5000)).getContent())
        .extracting(ShipType::getId)
        .doesNotContain(javelin.getId());
    assertThat(events(OVERRIDE_CHANGED))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.get("details").toString())
              .contains("from=AUTOMATIC")
              .contains("to=CONCEPT_SHIP");
          assertThat(event.get("actor_user_id")).isEqualTo(adminId);
          assertThat(event.get("subject_label")).isEqualTo(TAG + " Javelin");
        });
    assertThat(events(MARK_CHANGED))
        .singleElement()
        .satisfies(event ->
            assertThat(event.get("details").toString())
                .contains("cause=OVERRIDE")
                .contains("from=FLIGHT_READY")
                .contains("to=CONCEPT_SHIP"));
  }

  @Test
  void aStaleCounterIsAConflict_andChangesNothing() throws Exception {
    change(admin(), "CONCEPT_SHIP", 0).andExpect(status().isOk());

    change(admin(), "FLIGHT_READY", 0)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));

    ShipType stored = shipTypeRepository.findById(javelin.getId()).orElseThrow();
    assertThat(stored.getConceptOverride()).isEqualTo(ConceptOverride.CONCEPT_SHIP);
    assertThat(stored.getConceptOverrideVersion()).isEqualTo(1L);
    assertThat(events(OVERRIDE_CHANGED)).hasSize(1);
  }

  @Test
  void anOverrideThatLeavesTheMarkAlone_recordsOnlyTheOverrideChange() throws Exception {
    change(admin(), "FLIGHT_READY", 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.typeStatus").value("FLIGHT_READY"))
        .andExpect(jsonPath("$.conceptOverride.contradictsSources").value(false));

    assertThat(events(OVERRIDE_CHANGED)).hasSize(1);
    assertThat(events(MARK_CHANGED)).isEmpty();
    assertThat(
            OfferedShipTypes.isOffered(shipTypeRepository.findById(javelin.getId()).orElseThrow()))
        .isTrue();
  }

  @Test
  void backToAutomatic_theTypeIsOfferedAgain_andTheMarkChangeIsRecorded() throws Exception {
    change(admin(), "CONCEPT_SHIP", 0).andExpect(status().isOk());

    change(admin(), "AUTOMATIC", 1)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.typeStatus").value("FLIGHT_READY"))
        .andExpect(jsonPath("$.conceptOverride.version").value(2));

    assertThat(shipTypeRepository.findOffered(PageRequest.of(0, 5000)).getContent())
        .extracting(ShipType::getId)
        .contains(javelin.getId());
    assertThat(events(MARK_CHANGED))
        .extracting(event -> event.get("details").toString())
        .anySatisfy(
            details -> assertThat(details).contains("from=CONCEPT_SHIP", "to=FLIGHT_READY"));
  }

  @Test
  void theCurrentOverrideChangesAndRecordsNothing() throws Exception {
    change(admin(), "AUTOMATIC", 7)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conceptOverride.state").value("AUTOMATIC"))
        .andExpect(jsonPath("$.conceptOverride.version").value(0));

    assertThat(events(OVERRIDE_CHANGED)).isEmpty();
  }

  @Test
  void aWriteOfTheRowsOtherColumnsKeepsTheOverride() throws Exception {
    change(admin(), "CONCEPT_SHIP", 0).andExpect(status().isOk());
    ShipType stale = shipTypeRepository.findById(javelin.getId()).orElseThrow();

    stale.setNameFull(TAG + " Aegis Javelin");
    shipTypeRepository.saveAndFlush(stale);

    assertThat(
            jdbc.queryForObject(
                "SELECT concept_override FROM ship_type WHERE id = ?",
                String.class,
                javelin.getId()))
        .isEqualTo("CONCEPT_SHIP");
  }

  @Test
  void aTypeThePledgeDatasetLists_isAConceptShip_heldButNotOffered() {
    listByPledgeDataset();

    assertThat(shipTypeRepository.findConceptShipIds()).contains(javelin.getId());
    assertThat(shipTypeRepository.searchOfferedByName(TAG, PageRequest.of(0, 10)))
        .extracting(ShipType::getId)
        .doesNotContain(javelin.getId());
    assertThat(shipTypeRepository.searchHoldableByName(TAG, PageRequest.of(0, 10)))
        .extracting(ShipType::getId)
        .containsExactly(javelin.getId());
    assertThat(OfferedShipTypes.isOffered(javelin)).isFalse();
    assertThat(OfferedShipTypes.isHoldable(javelin)).isTrue();
  }

  @Test
  void theOverrideFlightReadyOffersATypeThePledgeDatasetLists() throws Exception {
    listByPledgeDataset();

    change(admin(), "FLIGHT_READY", 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.typeStatus").value("FLIGHT_READY"))
        .andExpect(jsonPath("$.conceptOverride.contradictsSources").value(true));

    assertThat(shipTypeRepository.findConceptShipIds()).doesNotContain(javelin.getId());
    assertThat(shipTypeRepository.searchOfferedByName(TAG, PageRequest.of(0, 10)))
        .extracting(ShipType::getId)
        .containsExactly(javelin.getId());
    assertThat(shipTypeRepository.searchHoldableByName(TAG, PageRequest.of(0, 10)))
        .extracting(ShipType::getId)
        .containsExactly(javelin.getId());
    assertThat(events(MARK_CHANGED))
        .singleElement()
        .satisfies(event ->
            assertThat(event.get("details").toString())
                .contains("from=IN_PRODUCTION")
                .contains("to=FLIGHT_READY"));
  }

  @Test
  void aRequestWithoutAStateOrCounterIsABadRequest_andAnUnknownTypeIsNotFound() throws Exception {
    send(admin(), javelin.getId(), "{\"version\":0}").andExpect(status().isBadRequest());
    send(admin(), javelin.getId(), "{\"state\":\"CONCEPT_SHIP\"}")
        .andExpect(status().isBadRequest());
    send(admin(), UUID.randomUUID(), "{\"state\":\"CONCEPT_SHIP\",\"version\":0}")
        .andExpect(status().isNotFound());
  }

  @Test
  void aLogisticianOrMemberCannotSetTheOverride() throws Exception {
    RequestPostProcessor logistician =
        jwt()
            .jwt(builder -> builder.subject(UUID.randomUUID().toString()))
            .authorities(
                new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                new SimpleGrantedAuthority("ROLE_LOGISTICIAN"));

    change(logistician, "CONCEPT_SHIP", 0).andExpect(status().isForbidden());

    assertThat(shipTypeRepository.findById(javelin.getId()).orElseThrow().getConceptOverride())
        .isEqualTo(ConceptOverride.AUTOMATIC);
  }

  /**
   * Lists the test's ship type in the pledge dataset, in production, through the one write of the
   * restricted columns, and re-reads it.
   */
  private void listByPledgeDataset() {
    shipTypeRepository.changeRsiPledge(
        List.of(javelin.getId()), true, RsiProductionStatus.IN_PRODUCTION);
    entityManager.refresh(javelin);
  }

  /**
   * Sends an override change of the test's ship type.
   *
   * @param caller the signed-in user the request runs as
   * @param state the override wanted
   * @param version the counter sent
   * @return the response to assert on
   * @throws Exception when the request fails
   */
  private ResultActions change(
      @NotNull RequestPostProcessor caller, @NotNull String state, long version) throws Exception {
    return send(
        caller, javelin.getId(), "{\"state\":\"" + state + "\",\"version\":" + version + "}");
  }

  /**
   * Sends an override request body for a ship type.
   *
   * @param caller the signed-in user the request runs as
   * @param id the ship type
   * @param body the JSON request body
   * @return the response to assert on
   * @throws Exception when the request fails
   */
  private ResultActions send(
      @NotNull RequestPostProcessor caller, @NotNull UUID id, @NotNull String body)
      throws Exception {
    return mockMvc.perform(
        put(PATH, id).contentType(MediaType.APPLICATION_JSON).content(body).with(caller));
  }

  /**
   * Reads the audit events of a type recorded for the test's ship type.
   *
   * @param eventType the audit event type's name
   * @return the events with their details, actor and label
   */
  private List<Map<String, Object>> events(@NotNull String eventType) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details, actor_user_id, subject_label FROM audit_event"
            + " WHERE event_type = ? AND subject_id = ?",
        eventType,
        javelin.getId());
  }

  /**
   * The test's admin as the caller.
   *
   * @return the request post-processor
   */
  private RequestPostProcessor admin() {
    return jwt()
        .jwt(builder -> builder.subject(adminId.toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_ADMIN"));
  }
}
