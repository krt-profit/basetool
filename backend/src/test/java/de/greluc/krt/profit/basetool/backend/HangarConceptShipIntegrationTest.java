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

package de.greluc.krt.profit.basetool.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * A member holds a concept ship through every hangar write: always pledged, never fitted, outside
 * every readiness (REQ-P4K-080, REQ-HANGAR-002, -015, -016, -017, -018, -019).
 */
@SpringBootTest
@Transactional
class HangarConceptShipIntegrationTest {

  private static final String NOT_OFFERED = "CATALOGUE_SHIP_TYPE_NOT_OFFERED";
  private static final String PREFIX = "Concept hold probe ";

  @Autowired private WebApplicationContext context;
  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditEventRepository auditEventRepository;

  private final JsonMapper objectMapper = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private User owner;
  private ShipType listed;
  private ShipType concept;
  private ShipType hiddenConcept;
  private ShipType notInGame;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setUsername("concept-hold-owner");
    owner = userRepository.saveAndFlush(owner);
    listed = shipType("Listed", UUID.randomUUID(), false, false);
    concept = shipType("Kraken", null, false, true);
    hiddenConcept = shipType("Odin", null, true, true);
    notInGame = shipType("Twin", null, false, false);
  }

  private ShipType shipType(String name, @Nullable UUID p4kUuid, boolean hidden, boolean marked) {
    ShipType shipType = new ShipType();
    shipType.setName(PREFIX + name);
    shipType.setP4kUuid(p4kUuid);
    shipType.setHidden(hidden);
    ShipType saved = shipTypeRepository.saveAndFlush(shipType);
    if (!marked) {
      return saved;
    }
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        saved.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    return shipTypeRepository.findById(saved.getId()).orElseThrow();
  }

  @Test
  void theHoldableListHoldsTheOfferedTypesAndTheConceptShipsThatAreNotHidden() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/ship-types")
                .with(as(owner))
                .param("holdable", "true")
                .param("query", PREFIX)
                .param("sort", "name,asc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(2))
        .andExpect(jsonPath("$.content[0].id").value(concept.getId().toString()))
        .andExpect(jsonPath("$.content[0].typeStatus").value("CONCEPT_SHIP"))
        .andExpect(jsonPath("$.content[1].id").value(listed.getId().toString()));
    mockMvc
        .perform(get("/api/v1/ship-types").with(as(owner)).param("query", PREFIX))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(listed.getId().toString()));
  }

  @Test
  void aNewShipOfAConceptTypeIsPledgedAndNeverFitted() throws Exception {
    create(concept, true, ShipOrigin.PLEDGE)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shipType.typeStatus").value("CONCEPT_SHIP"))
        .andExpect(jsonPath("$.origin.value").value("PLEDGE"))
        .andExpect(jsonPath("$.origin.locked").value(false))
        .andExpect(jsonPath("$.fitted").value(false));
  }

  @Test
  void anAdminAddsAConceptShipToAMembersHangar() throws Exception {
    User admin = new User();
    admin.setId(UUID.randomUUID());
    admin.setUsername("concept-hold-admin");
    userRepository.saveAndFlush(admin);

    mockMvc
        .perform(
            post("/api/v1/hangar/admin/users/{userId}/ships", owner.getId())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(admin.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(concept, true, null, ShipOrigin.PLEDGE)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.origin.value").value("PLEDGE"))
        .andExpect(jsonPath("$.fitted").value(false));
  }

  @Test
  void aNewShipOfAConceptTypeBoughtInGameIsRefused() throws Exception {
    long before = shipRepository.count();

    create(concept, false, ShipOrigin.IN_GAME).andExpect(status().isBadRequest());

    assertThat(shipRepository.count()).isEqualTo(before);
  }

  @Test
  void aNewShipOfAHiddenConceptTypeOrOfATypeNeitherOfferedNorAConceptShipIsRefused()
      throws Exception {
    create(hiddenConcept, false, ShipOrigin.PLEDGE)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value(NOT_OFFERED));
    create(notInGame, false, ShipOrigin.PLEDGE)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value(NOT_OFFERED));
  }

  @Test
  void aShipRetypedToAConceptTypeTurnsPledgedAndLosesItsFittedMark() throws Exception {
    Ship ship = ownedShip(listed, ShipOrigin.IN_GAME, true);

    edit(ship, concept, true, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.origin.value").value("PLEDGE"))
        .andExpect(jsonPath("$.fitted").value(false));

    assertThat(auditEventRepository.findAll())
        .filteredOn(e -> e.getEventType() == AuditEventType.HANGAR_SHIP_UPDATED)
        .filteredOn(e -> ship.getId().equals(e.getSubjectId()))
        .singleElement()
        .satisfies(e -> assertThat(e.getDetails()).contains("changed=origin,fitted,shipType"));
  }

  @Test
  void aShipOfAConceptTypeRefusesAnotherOriginThanPledge() throws Exception {
    Ship ship = ownedShip(concept, ShipOrigin.PLEDGE, false);

    edit(ship, concept, false, ShipOrigin.IN_GAME).andExpect(status().isBadRequest());

    assertThat(shipRepository.findById(ship.getId()).orElseThrow().getOrigin())
        .isEqualTo(ShipOrigin.PLEDGE);
  }

  @Test
  void aShipRetypedAwayFromAConceptTypeKeepsPledgeAndMayChangeItAgain() throws Exception {
    Ship ship = ownedShip(concept, ShipOrigin.PLEDGE, false);

    edit(ship, listed, true, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.origin.value").value("PLEDGE"))
        .andExpect(jsonPath("$.fitted").value(true));
    shipRepository.flush();
    edit(ship, listed, true, ShipOrigin.IN_GAME, 1L)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.origin.value").value("IN_GAME"));
  }

  @Test
  void theReadinessAndTheFittedFilterLeaveConceptShipsOut() throws Exception {
    ownedShip(listed, ShipOrigin.PLEDGE, true);
    ownedShip(listed, ShipOrigin.PLEDGE, false);
    ownedShip(concept, ShipOrigin.PLEDGE, false);

    mockMvc
        .perform(get("/api/v1/hangar/my-ships/readiness").with(as(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(2))
        .andExpect(jsonPath("$.fitted").value(1));
    mockMvc
        .perform(get("/api/v1/hangar/my-ships").with(as(owner)).param("fitted", "false"))
        .andExpect(jsonPath("$.totalElements").value(1));
    mockMvc
        .perform(get("/api/v1/hangar/my-ships").with(as(owner)))
        .andExpect(jsonPath("$.totalElements").value(3));
  }

  @Test
  void markingShipsBoughtInGameSkipsConceptShips() throws Exception {
    Ship flightReady = ownedShip(listed, ShipOrigin.UNKNOWN, false);
    Ship held = ownedShip(concept, ShipOrigin.PLEDGE, false);

    mockMvc
        .perform(
            post("/api/v1/hangar/ships/bulk-origin")
                .with(as(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new ShipBulkOriginRequestDto(
                            List.of(flightReady.getId(), held.getId()), ShipOrigin.IN_GAME))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(1))
        .andExpect(jsonPath("$.skipped").value(1));

    assertThat(shipRepository.findById(held.getId()).orElseThrow().getOrigin())
        .isEqualTo(ShipOrigin.PLEDGE);
  }

  @Test
  void theImportAddsAHoldableConceptShipAndSkipsTheTypesAMemberMayNotHold() throws Exception {
    Ship kept = ownedShip(hiddenConcept, ShipOrigin.UNKNOWN, false);

    mockMvc
        .perform(
            multipart("/api/v1/hangar/import/ships")
                .file(fleetview("Kraken", "Odin", "Odin", "Twin"))
                .with(as(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.importedCount").value(1))
        .andExpect(jsonPath("$.updatedCount").value(1))
        .andExpect(jsonPath("$.skippedShips.length()").value(2));

    assertThat(shipRepository.findById(kept.getId()).orElseThrow().effectiveOrigin())
        .isEqualTo(ShipOrigin.PLEDGE);
    assertThat(shipRepository.findByOwnerId(owner.getId()))
        .filteredOn(s -> s.getShipType().getId().equals(concept.getId()))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.effectiveOrigin()).isEqualTo(ShipOrigin.PLEDGE);
          assertThat(s.isOriginLocked()).isTrue();
          assertThat(s.isFitted()).isFalse();
        });
  }

  private @NotNull MockMultipartFile fleetview(String... names) {
    StringBuilder json = new StringBuilder("[");
    for (int i = 0; i < names.length; i++) {
      if (i > 0) {
        json.append(',');
      }
      json.append("{\"name\":\"")
          .append(PREFIX)
          .append(names[i])
          .append("\",\"shipname\":\"\",\"type\":\"ship\"}");
    }
    json.append(']');
    return new MockMultipartFile(
        "file",
        "fleetview.json",
        "application/json",
        json.toString().getBytes(StandardCharsets.UTF_8));
  }

  private @NotNull Ship ownedShip(
      @NotNull ShipType shipType, @NotNull ShipOrigin origin, boolean fitted) {
    Ship ship = new Ship();
    ship.setName("Concept hold ship");
    ship.setShipType(shipType);
    ship.setOwner(owner);
    ship.setInsurance("LTI");
    ship.setOrigin(origin);
    ship.setFitted(fitted);
    return shipRepository.saveAndFlush(ship);
  }

  private @NotNull ResultActions create(
      @NotNull ShipType shipType, boolean fitted, @Nullable ShipOrigin origin) throws Exception {
    return mockMvc.perform(
        post("/api/v1/hangar/ships")
            .with(as(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(shipType, fitted, null, origin)));
  }

  private @NotNull ResultActions edit(
      @NotNull Ship ship, @NotNull ShipType shipType, boolean fitted, @Nullable ShipOrigin origin)
      throws Exception {
    return edit(ship, shipType, fitted, origin, ship.getVersion());
  }

  private @NotNull ResultActions edit(
      @NotNull Ship ship,
      @NotNull ShipType shipType,
      boolean fitted,
      @Nullable ShipOrigin origin,
      @Nullable Long version)
      throws Exception {
    return mockMvc.perform(
        put("/api/v1/hangar/ships/{id}", ship.getId())
            .with(as(owner))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(shipType, fitted, version, origin)));
  }

  private @NotNull String body(
      @NotNull ShipType shipType,
      boolean fitted,
      @Nullable Long version,
      @Nullable ShipOrigin origin) {
    return objectMapper.writeValueAsString(
        new ShipRequestDto(
            "Concept hold ship", shipType.getId(), "LTI", null, fitted, version, null, origin));
  }

  private static @NotNull RequestPostProcessor as(@NotNull User caller) {
    return jwt()
        .jwt(builder -> builder.subject(caller.getId().toString()))
        .authorities(new SimpleGrantedAuthority("HANGAR_WRITE"));
  }
}
