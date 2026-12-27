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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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

/** An administrator bans members from sharing and lifts it, with audit and notice. */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class SharingBanControllerTest {

  private static final String BANS = "/api/v1/loadouts/sharing-bans";

  @Autowired private WebApplicationContext context;
  @Autowired private ShareCodes shareCodes;
  @Autowired private SharingBans bans;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private User member;
  private UUID admin;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures members = HangarFixtures.of(context).withTag("BanAdmin");
    member = members.user("member");
    admin = members.user("admin").getId();
  }

  @Test
  void settingABan_endsBothKinds_auditsOnce_andTellsTheMember() throws Exception {
    share(ShareKind.LOADOUT);
    share(ShareKind.LOADOUT);
    ShareTarget route = share(ShareKind.ROUTE);

    ask(put(BANS + "/{id}", member.getId()), Roles.ADMIN).andExpect(status().isNoContent());
    ask(put(BANS + "/{id}", member.getId()), Roles.ADMIN).andExpect(status().isNoContent());

    assertThat(shareCodes.isBanned(member.getId())).isTrue();
    assertThat(shareCodes.codeOf(route)).isEmpty();
    List<Map<String, Object>> rows = audits();
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst())
        .containsEntry("event_type", "SHARING_BAN_SET")
        .containsEntry("subject_id", member.getId())
        .containsEntry("details", "loadoutShares=2 routeShares=1");
    assertThat(notices()).containsExactly(NotificationEventType.SHARING_BAN_SET);
    ask(get(BANS).param("size", "100"), Roles.ADMIN)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].memberId", hasItem(member.getId().toString())))
        .andExpect(jsonPath("$.content[*].memberName", hasItem(member.getEffectiveName())));
  }

  @Test
  void liftingABan_auditsOnce_andTellsTheMember() throws Exception {
    bans.ban(member.getId());

    ask(delete(BANS + "/{id}", member.getId()), Roles.ADMIN).andExpect(status().isNoContent());
    ask(delete(BANS + "/{id}", member.getId()), Roles.ADMIN).andExpect(status().isNoContent());

    assertThat(shareCodes.isBanned(member.getId())).isFalse();
    List<Map<String, Object>> rows = audits();
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst())
        .containsEntry("event_type", "SHARING_BAN_LIFTED")
        .containsEntry("details", null);
    assertThat(notices()).containsExactly(NotificationEventType.SHARING_BAN_LIFTED);
  }

  @Test
  void anUnknownMember_isNotFound_andAPageOutOfRangeIsRefused() throws Exception {
    UUID unknown = UUID.randomUUID();

    ask(put(BANS + "/{id}", unknown), Roles.ADMIN).andExpect(status().isNotFound());
    ask(delete(BANS + "/{id}", unknown), Roles.ADMIN).andExpect(status().isNotFound());
    ask(get(BANS).param("size", "101"), Roles.ADMIN).andExpect(status().isBadRequest());
    ask(get(BANS).param("page", "-1"), Roles.ADMIN).andExpect(status().isBadRequest());
  }

  @Test
  void onlyAnAdministrator_mayUseTheEndpoints() throws Exception {
    for (String role : List.of(Roles.KRT_MEMBER, Roles.LOGISTICIAN, Roles.MISSION_MANAGER)) {
      ask(get(BANS), role).andExpect(status().isForbidden());
      ask(put(BANS + "/{id}", member.getId()), role).andExpect(status().isForbidden());
      ask(delete(BANS + "/{id}", member.getId()), role).andExpect(status().isForbidden());
    }

    assertThat(shareCodes.isBanned(member.getId())).isFalse();
  }

  private ShareTarget share(ShareKind kind) {
    ShareTarget target = new ShareTarget(kind, UUID.randomUUID());
    shareCodes.share(target, member.getId());
    return target;
  }

  private List<Map<String, Object>> audits() {
    return jdbc.queryForList(
        "SELECT * FROM audit_event WHERE domain = 'LOADOUT' AND target_user_id = ?"
            + " ORDER BY occurred_at, id",
        member.getId());
  }

  private List<NotificationEventType> notices() {
    return events.stream(NoticeEvent.class)
        .filter(notice -> member.getId().equals(notice.contextRecipientUserId()))
        .map(NoticeEvent::eventType)
        .toList();
  }

  private ResultActions ask(MockHttpServletRequestBuilder request, String role) throws Exception {
    return mockMvc.perform(
        request.with(
            jwt()
                .jwt(token -> token.subject(admin.toString()))
                .authorities(new SimpleGrantedAuthority(Roles.authority(role)))));
  }
}
