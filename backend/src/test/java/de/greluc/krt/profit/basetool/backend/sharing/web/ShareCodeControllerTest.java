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

package de.greluc.krt.profit.basetool.backend.sharing.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.internal.ShareLookupDto;
import de.greluc.krt.profit.basetool.backend.sharing.internal.ShareLookupRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** Covers the answers of the lookup endpoint (REQ-TRADE-090). */
@SpringBootTest
@Transactional
class ShareCodeControllerTest {

  private static final String LOOKUP = "/api/v1/share-codes/lookup";
  private static final String CODE = "R1KQ2M9X0D";
  private static final int BUDGET = 30;

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    member = HangarFixtures.of(context).withTag("ShareWeb").user("reader").getId();
  }

  @Test
  void aVisitorWithoutALogin_isRefused() throws Exception {
    mockMvc
        .perform(
            post(LOOKUP)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + CODE + "\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void unknownAndMalformedCodes_answerAlike_andTheThirtyFirstLookupMustWait() throws Exception {
    String unknown =
        lookUp(CODE)
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(unknown).doesNotContain(CODE);
    lookUp("x").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    for (int call = 2; call < BUDGET; call++) {
      lookUp(CODE).andExpect(status().isNotFound());
    }

    lookUp(CODE)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
  }

  @Test
  void theAnswerNamesKindAndCode_andNoTextFormTellsTheCode() {
    ShareCodeController controller =
        new ShareCodeController((input, _) ->
            new OpenedShare(
                ShareCode.parse(input).orElseThrow(),
                new ShareTarget(ShareKind.ROUTE, UUID.randomUUID())));
    ShareLookupRequest request = new ShareLookupRequest("r1kq-2m9x-0d");

    ShareLookupDto answer = controller.lookUpShareCode(request, member);

    assertThat(answer).isEqualTo(new ShareLookupDto(ShareKind.ROUTE, CODE));
    assertThat(answer.toString()).doesNotContain(CODE);
    assertThat(request.toString()).doesNotContain("r1kq");
  }

  private ResultActions lookUp(String code) throws Exception {
    return mockMvc.perform(
        post(LOOKUP)
            .with(
                jwt()
                    .jwt(token -> token.subject(member.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"" + code + "\"}"));
  }
}
