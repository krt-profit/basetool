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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.RecipeFixtures.quality;
import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedMembership;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Covers who reads the active loadouts of a unit's ships, and what stays with the owner
 * (REQ-LOADOUT-033, REQ-LOADOUT-034).
 */
@SpringBootTest
@Transactional
class UnitLoadoutReadsTest {

  private static final String LINES = "/api/v1/loadouts/unit-ships";
  private static final String LOADOUT = LINES + "/{ship}";
  private static final String NAME = "Geheime Eskorte";
  private static final String NOTE = "Geheimer Merksatz";
  private static final Pattern CORRELATION_ID = Pattern.compile("\"correlationId\":\"[^\"]+\"");

  @Autowired private WebApplicationContext context;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private ActiveLoadoutService marks;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private Squadron unit;
  private User owner;
  private User officer;
  private Ship ship;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String tag = "Unit" + UUID.randomUUID().toString().substring(0, 8);
    hangar = HangarFixtures.of(context).withTag(tag);
    parts = new EquipmentFixtures(context, hangar);
    new RecipeFixtures(context).recipe(parts.otherShield, 1, null);
    unit = persistedSquadron(squadrons, tag, null);
    owner = hangar.member("owner");
    persistedMembership(memberships, owner, unit.getId());
    officer = leaderOf("officer", unit);
    ship = hangar.ship(owner, parts.type, ownedBy(unit));
  }

  @Test
  void anOfficerOfTheUnit_readsLineAndLoadout_withoutWhatIsPrivate() throws Exception {
    fly(ship, 900);

    ResultActions lines =
        as(officer, linesOf(parts.type.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].shipId").value(ship.getId().toString()))
            .andExpect(jsonPath("$[0].standard").value(false))
            .andExpect(jsonPath("$[0].stale").value(false));
    ResultActions loadout =
        as(officer, get(LOADOUT, ship.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.standard").value(false))
            .andExpect(
                jsonPath("$.slots[?(@.path == 'shield')].part.itemId")
                    .value(parts.otherShield.toString()))
            .andExpect(jsonPath("$.qualities.length()").value(1))
            .andExpect(jsonPath("$.qualities[0].slot").value(SHIELD))
            .andExpect(jsonPath("$.qualities[0].quality").value(900));

    for (ResultActions answer : List.of(lines, loadout)) {
      assertThat(answer.andReturn().getResponse().getContentAsString())
          .doesNotContain(NAME, NOTE, "CRAFTED", "erkul")
          .doesNotContainIgnoringCase("acquisition")
          .doesNotContainIgnoringCase("blueprint")
          .doesNotContainIgnoringCase("note");
    }
  }

  @Test
  void aLoadoutWithAPartThatHasNoSlotLeft_isMarkedInTheLine() throws Exception {
    fly(ship, 900);
    parts.dropPort(SHIELD);
    entityManager.flush();
    entityManager.clear();

    as(officer, linesOf(parts.type.getId())).andExpect(jsonPath("$[0].stale").value(true));
  }

  @Test
  void withoutAnActiveLoadout_theDefaultOneIsRead() throws Exception {
    as(officer, linesOf(parts.type.getId())).andExpect(jsonPath("$[0].standard").value(true));
    as(officer, get(LOADOUT, ship.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.standard").value(true))
        .andExpect(
            jsonPath("$.slots[?(@.path == 'shield')].part.itemId").value(parts.shield.toString()));
  }

  @Test
  void aMemberOfTheUnitWithoutRank_andAnOfficerOfAnotherUnit_readNothing() throws Exception {
    fly(ship, 900);
    User comrade = hangar.member("comrade");
    persistedMembership(memberships, comrade, unit.getId());
    User foreign = leaderOf("foreign", persistedSquadron(squadrons, unit.getName() + " 2", null));

    for (User reader : List.of(comrade, foreign)) {
      as(reader, linesOf(parts.type.getId()))
          .andExpect(status().isOk())
          .andExpect(content().json("[]"));
      assertThat(refusal(reader, ship.getId())).isEqualTo(refusal(reader, UUID.randomUUID()));
    }
  }

  @Test
  void aShipThatLeftTheUnit_isAnsweredLikeAnUnknownOne() throws Exception {
    Ship elsewhere = hangar.ship(owner, parts.type);

    assertThat(refusal(officer, elsewhere.getId())).isEqualTo(refusal(officer, UUID.randomUUID()));
    as(officer, linesOf(parts.type.getId())).andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void aTypeThatCarriesNoLoadouts_hasNoLineAndNoLoadout() throws Exception {
    fly(ship, 900);
    hangar.markConcept(parts.type);
    entityManager.flush();
    entityManager.clear();

    as(officer, linesOf(parts.type.getId())).andExpect(content().json("[]"));
    as(officer, get(LOADOUT, ship.getId())).andExpect(status().isNotFound());
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheShips() throws Exception {
    fly(ship, 900);
    hangar.ship(owner, parts.type, ownedBy(unit));
    long few = queries(2);

    for (int index = 0; index < 4; index++) {
      fly(hangar.ship(owner, parts.type, ownedBy(unit)), 900);
      hangar.ship(owner, parts.type, ownedBy(unit));
    }

    assertThat(queries(10)).isEqualTo(few);
  }

  private long queries(int ships) throws Exception {
    entityManager.flush();
    entityManager.clear();
    return StatementCounter.preparedBy(() ->
        as(officer, linesOf(parts.type.getId())).andExpect(jsonPath("$.length()").value(ships)));
  }

  private void fly(@NotNull Ship flown, int quality) {
    UUID loadout =
        loadouts.create(owner.getId(), flown.getId(), new LoadoutCreateRequest(NAME, null)).id();
    equipment.save(
        owner.getId(),
        loadout,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(
                    SHIELD,
                    parts.otherShield,
                    Acquisition.CRAFTED,
                    null,
                    List.of(quality(0, quality)))),
            null,
            List.of()));
    notes.create(owner.getId(), loadout, new LoadoutNoteCreateRequest(SHIELD, NOTE));
    marks.change(owner.getId(), flown.getId(), new ActiveLoadoutRequest(loadout, 0L));
  }

  private @NotNull User leaderOf(@NotNull String name, @NotNull Squadron led) {
    User leader = hangar.member(name);
    OrgUnitMembership membership = persistedMembership(memberships, leader, led.getId());
    membership.setRole(MembershipRole.STAFFELLEITER);
    memberships.saveAndFlush(membership);
    return leader;
  }

  private @NotNull String refusal(@NotNull User reader, @NotNull UUID asked) throws Exception {
    String body =
        as(reader, get(LOADOUT, asked))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return CORRELATION_ID.matcher(body.replace(asked.toString(), "ID")).replaceAll("");
  }

  private static @NotNull MockHttpServletRequestBuilder linesOf(@NotNull UUID shipType) {
    return get(LINES).param("shipTypeId", shipType.toString());
  }

  private @NotNull ResultActions as(
      @NotNull User reader, @NotNull MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc.perform(
        request.with(
            jwt()
                .jwt(token -> token.subject(reader.getId().toString()))
                .authorities(
                    new SimpleGrantedAuthority(Roles.ROLE_PREFIX + Roles.KRT_MEMBER),
                    new SimpleGrantedAuthority(Permissions.HANGAR_READ))));
  }
}
