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

package de.greluc.krt.profit.basetool.frontend.sharing.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupDto;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The pages' lookup of a share code (REQ-TRADE-088, REQ-TRADE-090). */
@SpringBootTest
class ShareCodeProxyControllerTest {

  private static final String BACKEND = "/api/v1/share-codes/lookup";
  private static final ShareLookupRequest TYPED = new ShareLookupRequest("r1kq-2m9x-0d");

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @ParameterizedTest
  @CsvSource({"LOADOUT", "ROUTE"})
  void aCode_isAnsweredWithItsKind_andKeptNowhere(String kind) throws Exception {
    when(backendApiClient.post(BACKEND, TYPED, ShareLookupDto.class))
        .thenReturn(new ShareLookupDto(kind, "R1KQ2M9X0D"));

    lookUp()
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.kind").value(kind))
        .andExpect(jsonPath("$.code").value("R1KQ2M9X0D"));
  }

  @ParameterizedTest
  @CsvSource({"404,NOT_FOUND", "429,RATE_LIMIT_EXCEEDED"})
  void aRefusal_reachesThePageWithItsReason(int status, String code) throws Exception {
    when(backendApiClient.post(BACKEND, TYPED, ShareLookupDto.class))
        .thenThrow(
            new BackendServiceException("refused", null, status, code, null, List.of(), "Nein."));

    lookUp().andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  @Test
  void theTextOfARecord_namesNoCode() {
    assertThat(TYPED.toString()).doesNotContain("2m9x");
    assertThat(new ShareLookupDto("LOADOUT", "R1KQ2M9X0D").toString()).doesNotContain("2M9X");
  }

  private ResultActions lookUp() throws Exception {
    return mockMvc.perform(
        post("/api/proxy/share-codes/lookup")
            .header("X-Requested-With", "XMLHttpRequest")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_USER")))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"r1kq-2m9x-0d\"}"));
  }
}
