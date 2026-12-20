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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders {@code /admin/p4k-import} on the list pattern (REQ-UI-027): page head under the
 * "Stammdaten" eyebrow, the upload and the job list as cards, the stacked job table whose rows the
 * page script fills, the empty-state hook the script toggles, the APPLY dialog with its checkbox,
 * Build line and Build-check notice, and the Build line of the version-2 import (REQ-P4K-005,
 * REQ-P4K-009, REQ-P4K-107).
 */
@SpringBootTest
class AdminP4kImportPagePatternRenderTest {

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /** The page carries the list-pattern frame and keeps every hook {@code p4k-import.js} reads. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void rendersTheListPattern() throws Exception {
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String html =
        mockMvc
            .perform(get("/admin/p4k-import").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Stammdaten<")
        .contains("<h1>P4K-Import</h1>")
        .doesNotContain("data-testid=\"page-head-count\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("krt-admin-banner")
        .doesNotContain("hud-box");
    String main = html.substring(html.indexOf("<main"), html.indexOf("</main>"));
    assertThat(main.split("btn--cta", -1)).hasSize(3);
    assertThat(main)
        .contains("id=\"krt-p4k-upload-btn\" class=\"btn btn--cta\"")
        .contains("id=\"krt-p4k-apply-confirm\" class=\"btn btn--cta\"")
        .contains("class=\"data-table data-table--stack\"")
        .contains("<tbody id=\"krt-p4k-jobs\">")
        .containsPattern(
            "id=\"krt-p4k-jobs-empty\" class=\"empty-state\" data-testid=\"empty-state\" hidden")
        .containsPattern("<dialog class=\"krt-modal-overlay\" id=\"krt-p4k-apply-modal\"")
        .doesNotContain("id=\"krt-p4k-apply-panel\"")
        .contains("<th>Build</th>")
        .contains("id=\"krt-p4k-apply-build\" class=\"m-0\" data-testid=\"p4k-apply-build\" hidden")
        .containsPattern(
            "id=\"krt-p4k-build-notice\" class=\"alert alert-warning p4k-build-notice\""
                + " role=\"alert\"")
        .contains("<input type=\"checkbox\" id=\"krt-p4k-reapply\">")
        .contains("Gleichen Build trotzdem erneut anwenden")
        .containsPattern(
            "data-same-text=\"Der neueste angewendete Import tr[^\"]*"
                + "\\(\\{0\\}, Change \\{1\\}, angewendet am \\{2\\}\\)")
        .containsPattern(
            "data-older-text=\"Der neueste angewendete Import tr[^\"]*"
                + "\\(\\{0\\}, Change \\{1\\}, angewendet am \\{2\\}\\)")
        .contains("id=\"krt-p4k-results\"")
        .contains("id=\"krt-p4k-report\" class=\"list-panel p4k-panel\"")
        .contains("id=\"krt-p4k-review-group\" class=\"list-panel\"")
        .contains("class=\"toolbar p4k-list-toolbar\"")
        .contains("accept=\".json,.gz,.zst,")
        .contains("type=\"checkbox\" id=\"krt-p4k-create-new\">")
        .contains("id=\"krt-p4k-would-create\"")
        .contains("id=\"krt-p4k-build-line\" hidden")
        .contains("id=\"krt-p4k-build-patch\"")
        .doesNotContain("krt-p4k-seed");
    assertThat(html)
        .contains("/css/pages/catalogue/admin-p4k-import.css")
        .contains("/js/catalogue/p4k-import.js");
  }
}
