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

package de.greluc.krt.profit.basetool.frontend.shell.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The „Open-Source-Lizenzen“ page (REQ-UI-021): public like the other legal pages (REQ-SEC-052),
 * rendered from the build-time report, and linked from the footer beside the terms; the source link
 * and the version are for a signed-in caller only (ADR-0424).
 */
@SpringBootTest
class OssLicensesControllerTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @MockitoBean
  private de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient backendApiClient;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void rendersForAnAnonymousVisitor() throws Exception {
    mockMvc
        .perform(get("/licenses"))
        .andExpect(status().isOk())
        .andExpect(view().name("shell/licenses"))
        .andExpect(model().attribute("ossAvailable", true));
  }

  @Test
  void aSignedOutVisitorGetsNeitherTheSourceLinkNorTheVersion() throws Exception {
    String html =
        mockMvc
            .perform(get("/licenses").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .doesNotContain("data-testid=\"licenses-source-link\"")
        .doesNotContain("https://github.com/krt-profit/basetool\"")
        .containsPattern(
            "class=\"oss-meta\">\\s*\\d+ Komponenten\\s+\\S+\\s+\\d+ Lizenzen\\s*</p>");
  }

  @Test
  void aSignedInCallerGetsTheSourceLinkAndTheVersion() throws Exception {
    String html =
        mockMvc
            .perform(
                get("/licenses")
                    .locale(Locale.GERMAN)
                    .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"licenses-source-link\"")
        .containsPattern(
            "class=\"oss-meta\">\\s*\\d+ Komponenten\\s+\\S+\\s+\\d+"
                + " Lizenzen\\s+\\S+\\s+v[^<\\s]+\\s*</p>");
  }

  @Test
  void listsTheShippedComponentsGroupedByLicence() throws Exception {
    String html =
        mockMvc
            .perform(get("/licenses").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("Open-Source-Lizenzen")
        .contains("Apache License 2.0")
        .contains("SPDX: Apache-2.0")
        .contains("org.springframework:spring-core")
        .contains("SIL Open Font License 1.1")
        .contains("Lato")
        .doesNotContain("org.aspectj:aspectjweaver");
  }

  /**
   * The page follows the legal text pattern: the page head with the legal eyebrow, the text on a
   * card limited to the reading measure, one collapsible block per licence, and no HUD box.
   *
   * @throws Exception if the request fails
   */
  @Test
  void rendersTheTextPagePattern() throws Exception {
    String html =
        mockMvc
            .perform(get("/licenses").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Rechtliches<")
        .contains("<h1>Open-Source-Lizenzen</h1>")
        .contains("class=\"card legal-doc\"")
        .contains("<details class=\"hud-details oss-group\">")
        .doesNotContain("hud-box");
  }

  @Test
  void theFooterLinksThePageBesideTheTerms() throws Exception {
    String html =
        mockMvc
            .perform(get("/impressum"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    int footer = html.indexOf("krt-footer-links");
    assertThat(footer).isPositive();
    String footerLinks = html.substring(footer, html.indexOf("</div>", footer));
    assertThat(footerLinks).contains("href=\"/terms\"").contains("href=\"/licenses\"");
    assertThat(footerLinks.indexOf("/licenses")).isGreaterThan(footerLinks.indexOf("/terms"));
  }
}
