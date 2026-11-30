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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.BeforeTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * A mission unit write reads the concept mark of the assigned ship's type from the database after
 * it locks the ship, so a mark committed after its transaction loaded the type refuses the ship
 * although the persistence context still holds the type unmarked (REQ-P4K-080).
 *
 * <p>The ship type is committed before the test transaction, so another transaction can mark it,
 * and deleted after it; everything else rolls back with the test transaction, which the unit write
 * joins.
 */
@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
class MissionUnitConceptMarkReadIntegrationTest {

  private static final String TAG =
      "UnitConceptRead" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private WebApplicationContext context;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionParticipantService missionParticipantService;

  private UUID shipTypeId;
  private User owner;
  private Ship ship;
  private UUID missionId;

  @BeforeTransaction
  void commitFlightReadyShipType() {
    ShipType type = new ShipType();
    type.setName(TAG + " Javelin");
    type.setP4kUuid(UUID.randomUUID());
    shipTypeId = shipTypeRepository.saveAndFlush(type).getId();
  }

  @AfterTransaction
  void deleteShipType() {
    shipTypeRepository.deleteById(shipTypeId);
  }

  @BeforeEach
  void setUp() {
    owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setUsername(TAG + "-owner");
    owner = userRepository.saveAndFlush(owner);

    Ship held = new Ship();
    held.setName("Private name " + UUID.randomUUID());
    held.setShipType(shipTypeRepository.findById(shipTypeId).orElseThrow());
    held.setInsurance("LTI");
    held.setOwner(owner);
    held.setOrigin(ShipOrigin.PLEDGE);
    ship = shipRepository.saveAndFlush(held);

    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName(TAG + " mission");
    mission.setStatus("PLANNED");
    missionId = missionRepository.save(mission).getId();
    missionParticipantService.addParticipant(
        missionId, owner.getId(), null, null, null, null, null);
  }

  @Test
  void aConceptMarkCommittedAfterTheTransactionLoadedTheType_refusesTheShip() throws Exception {
    assertThat(ConceptShips.isConceptShip(shipTypeRepository.findById(shipTypeId).orElseThrow()))
        .isFalse();

    markConceptShipInAnotherTransaction();

    assertThat(ConceptShips.isConceptShip(shipTypeRepository.findById(shipTypeId).orElseThrow()))
        .as("the persistence context still holds the type as it loaded it")
        .isFalse();
    mockMvc()
        .perform(
            post("/api/v1/missions/" + missionId + "/units")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(owner.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Escort\", \"shipId\": \"" + ship.getId() + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_SHIP_TYPE_NOT_OFFERED"));
  }

  /**
   * Sets the concept-ship override of the ship type and commits it in a transaction of its own, so
   * the test transaction's persistence context keeps the type it loaded.
   */
  private void markConceptShipInAnotherTransaction() {
    TransactionTemplate other = new TransactionTemplate(transactionManager);
    other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    Integer changed =
        other.execute(_ ->
            shipTypeRepository.changeConceptOverrideIfVersionMatches(
                shipTypeId, ConceptOverride.CONCEPT_SHIP, 0L));
    assertThat(changed).isEqualTo(1);
  }

  private MockMvc mockMvc() {
    return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }
}
