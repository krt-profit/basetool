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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharableLoadout;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The web answers of sharing a loadout, a refused one in the caller's language. */
@SpringBootTest
@Transactional
class LoadoutShareControllerTest {

  @Autowired private WebApplicationContext context;
  @Autowired private SharingBans bans;
  @Autowired private ShareCodes shareCodes;

  @Test
  void aShare_isAnsweredWithItsCode() throws Exception {
    SharableLoadout loadout = SharableLoadout.of(context);

    share(loadout, "de")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loadoutId").value(loadout.id().toString()))
        .andExpect(jsonPath("$.code").isNotEmpty());
  }

  @ParameterizedTest
  @CsvSource({"de, Ein Administrator hat das Teilen", "en, An administrator has blocked you"})
  void aBannedMember_isToldWhy_inTheirLanguage(String language, String detail) throws Exception {
    SharableLoadout loadout = SharableLoadout.of(context);
    bans.ban(loadout.owner().getId());

    share(loadout, language)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARING_BANNED"))
        .andExpect(jsonPath("$.detail").value(containsString(detail)));
  }

  @Test
  void theRoomOfAShare_admitsAnotherMember_andRefusesEveryOtherIdWithOneAnswer() throws Exception {
    SharableLoadout loadout = SharableLoadout.of(context);
    share(loadout, "de").andExpect(status().isOk());
    UUID shareId =
        shareCodes.shareIdsOf(ShareKind.LOADOUT, List.of(loadout.id())).get(loadout.id());

    access(shareId).andExpect(status().isNoContent());
    String unknown = refusal(UUID.randomUUID());
    assertThat(refusal(loadout.id())).isEqualTo(unknown);
    bans.ban(loadout.owner().getId());
    assertThat(refusal(shareId)).isEqualTo(unknown);
  }

  private String refusal(UUID shareId) throws Exception {
    return access(shareId)
        .andExpect(status().isNotFound())
        .andReturn()
        .getResponse()
        .getContentAsString()
        .replace(shareId.toString(), "ID")
        .replaceAll("\"(correlationId|timestamp)\":\"[^\"]*\"", "");
  }

  private ResultActions access(UUID shareId) throws Exception {
    return MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(
            get("/api/v1/loadouts/shared/{id}/access", shareId)
                .with(
                    jwt()
                        .jwt(token -> token.subject(UUID.randomUUID().toString()))
                        .authorities(
                            new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)))));
  }

  private ResultActions share(SharableLoadout loadout, String language) throws Exception {
    UUID ownerId = loadout.owner().getId();
    return MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(
            put("/api/v1/loadouts/{id}/share", loadout.id())
                .header("Accept-Language", language)
                .with(
                    jwt()
                        .jwt(token -> token.subject(ownerId.toString()))
                        .authorities(
                            new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)))));
  }
}
