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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharableLoadout;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * An administrator reads a member's loadouts without a trace of notes, deletes one and creates or
 * edits none (REQ-LOADOUT-036).
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class MemberLoadoutControllerTest {

  private static final String MEMBER = "/api/v1/loadouts/members/{member}";
  private static final String SHIP = MEMBER + "/ships/{ship}";
  private static final String LOADOUT = MEMBER + "/loadouts/{loadout}";
  private static final String OWN = "/api/v1/loadouts/{loadout}";
  private static final String NOTE = "Geheimer Merksatz";

  @Autowired private WebApplicationContext context;
  @Autowired private ShareCodes shareCodes;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private SharableLoadout loadout;
  private UUID owner;
  private UUID ship;
  private UUID admin;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    loadout = SharableLoadout.of(context);
    owner = loadout.owner().getId();
    ship =
        jdbc.queryForObject(
            "SELECT ship_id FROM ship_loadout WHERE id = ?", UUID.class, loadout.id());
    admin = HangarFixtures.of(context).withTag("Inspect" + UUID.randomUUID()).user("admin").getId();
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note)"
            + " VALUES (gen_random_uuid(), ?, 'nose', ?)",
        loadout.id(),
        NOTE);
  }

  @Test
  void anAdministrator_readsMarksListAndLoadout_withoutATraceOfNotes() throws Exception {
    ResultActions marks =
        asAdmin(get(MEMBER, owner).param("ships", ship.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sharingBanned").value(false))
            .andExpect(jsonPath("$.ships[0].loadouts").value(1));
    ResultActions list =
        asAdmin(get(SHIP, owner, ship))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.activeLoadoutId").isEmpty())
            .andExpect(jsonPath("$.loadouts[0].name").value("Escort"));
    ResultActions read =
        asAdmin(get(LOADOUT, owner, loadout.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Escort"))
            .andExpect(jsonPath("$.dormant").value(false))
            .andExpect(jsonPath("$.slots").isNotEmpty())
            .andExpect(jsonPath("$.calculation.values").isNotEmpty());

    for (ResultActions answer : List.of(marks, list, read)) {
      assertThat(answer.andReturn().getResponse().getContentAsString())
          .doesNotContainIgnoringCase("note")
          .doesNotContain(NOTE);
    }
  }

  @Test
  void aBannedMember_isMarkedAsBanned() throws Exception {
    asAdmin(put("/api/v1/loadouts/sharing-bans/{member}", owner)).andExpect(status().isNoContent());

    asAdmin(get(MEMBER, owner))
        .andExpect(jsonPath("$.sharingBanned").value(true))
        .andExpect(jsonPath("$.ships").isEmpty());
  }

  @Test
  void deleting_endsTheShare_isAuditedOnce_andTellsTheOwner() throws Exception {
    ask(put(OWN + "/share", loadout.id()), owner, Roles.KRT_MEMBER)
        .andExpect(status().is2xxSuccessful());

    asAdmin(delete(LOADOUT, owner, loadout.id())).andExpect(status().isNoContent());
    asAdmin(delete(LOADOUT, owner, loadout.id())).andExpect(status().isNotFound());

    asAdmin(get(SHIP, owner, ship)).andExpect(jsonPath("$.loadouts").isEmpty());
    assertThat(shareCodes.codesOf(ShareKind.LOADOUT, List.of(loadout.id()))).isEmpty();
    assertThat(audits())
        .singleElement()
        .satisfies(row -> {
          assertThat(row)
              .containsEntry("details", "entries=0 shared=true missionChoices=0")
              .containsEntry("target_user_id", owner);
          assertThat(row.toString()).doesNotContain(NOTE).doesNotContain("Escort");
        });
    assertThat(
            events.stream(NoticeEvent.class)
                .filter(
                    notice -> notice.eventType() == NotificationEventType.LOADOUT_DELETED_BY_ADMIN)
                .map(NoticeEvent::contextRecipientUserId))
        .containsExactly(owner);
  }

  @Test
  void aSharedLoadout_saysSo_andNeverNamesTheCode() throws Exception {
    asAdmin(get(LOADOUT, owner, loadout.id())).andExpect(jsonPath("$.shared").value(false));
    ask(put(OWN + "/share", loadout.id()), owner, Roles.KRT_MEMBER)
        .andExpect(status().is2xxSuccessful());
    String code =
        shareCodes.codesOf(ShareKind.LOADOUT, List.of(loadout.id())).get(loadout.id()).value();

    String shared =
        asAdmin(get(LOADOUT, owner, loadout.id()))
            .andExpect(jsonPath("$.shared").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(shared).doesNotContain(code);

    asAdmin(delete("/api/v1/loadouts/reported-shares/{loadout}/share", loadout.id()))
        .andExpect(status().isNoContent());
    asAdmin(get(LOADOUT, owner, loadout.id())).andExpect(jsonPath("$.shared").value(false));
  }

  @Test
  void anAdministrator_createsAndEditsNoLoadoutOfAMember() throws Exception {
    asAdmin(json(post("/api/v1/loadouts/ships/{ship}", ship), "{\"name\":\"Other\"}"))
        .andExpect(status().isNotFound());
    asAdmin(json(put(OWN + "/label", loadout.id()), "{\"name\":\"Other\",\"labelVersion\":0}"))
        .andExpect(status().isNotFound());
    asAdmin(
            json(
                put(OWN + "/equipment", loadout.id()),
                "{\"equipmentVersion\":0,\"entries\":[],\"assignments\":[]}"))
        .andExpect(status().isNotFound());
    asAdmin(get(OWN + "/notes", loadout.id())).andExpect(status().isNotFound());
  }

  @Test
  void aLoadoutOfAnotherMember_isMissing_likeAnUnknownOne() throws Exception {
    for (UUID other : List.of(admin, UUID.randomUUID())) {
      asAdmin(get(LOADOUT, other, loadout.id())).andExpect(status().isNotFound());
      asAdmin(delete(LOADOUT, other, loadout.id())).andExpect(status().isNotFound());
      asAdmin(get(SHIP, other, ship)).andExpect(status().isNotFound());
    }
    asAdmin(get(LOADOUT, owner, UUID.randomUUID())).andExpect(status().isNotFound());
  }

  @Test
  void onlyAnAdministrator_isAdmitted_notTheOwnerEither() throws Exception {
    for (String role : List.of(Roles.KRT_MEMBER, Roles.LOGISTICIAN, Roles.MISSION_MANAGER)) {
      ask(get(MEMBER, owner), owner, role).andExpect(status().isForbidden());
      ask(get(SHIP, owner, ship), owner, role).andExpect(status().isForbidden());
      ask(get(LOADOUT, owner, loadout.id()), owner, role).andExpect(status().isForbidden());
      ask(delete(LOADOUT, owner, loadout.id()), owner, role).andExpect(status().isForbidden());
    }
  }

  private List<Map<String, Object>> audits() {
    return jdbc.queryForList(
        "SELECT * FROM audit_event WHERE event_type = 'LOADOUT_DELETED' AND subject_id = ?",
        loadout.id());
  }

  private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
    return ask(request, admin, Roles.ADMIN);
  }

  private ResultActions ask(MockHttpServletRequestBuilder request, UUID member, String role)
      throws Exception {
    return mockMvc.perform(
        request.with(
            jwt()
                .jwt(token -> token.subject(member.toString()))
                .authorities(new SimpleGrantedAuthority(Roles.authority(role)))));
  }

  private static @NotNull MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }
}
