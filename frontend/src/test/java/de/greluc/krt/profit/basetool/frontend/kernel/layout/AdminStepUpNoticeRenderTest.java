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

package de.greluc.krt.profit.basetool.frontend.kernel.layout;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import jakarta.servlet.ServletContext;
import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * The step-up notice of the shell (REQ-SEC-082): an alert offering the sign-in with the second
 * factor, rendered only while the backend withholds the caller's Admin role.
 */
@SpringBootTest
class AdminStepUpNoticeRenderTest {

  @Autowired private WebApplicationContext context;

  @Autowired private ITemplateEngine templateEngine;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @MockitoBean private BackendApiClient backendApiClient;

  /**
   * Renders the notice fragment as the page head and the start page include it.
   *
   * @param locale the locale to render in
   * @param adminSecondFactorRequired the model flag, or {@code null} when the model lacks it
   * @return the rendered markup
   */
  private @NotNull String notice(
      @NotNull Locale locale, @Nullable Boolean adminSecondFactorRequired) {
    ServletContext servletContext = context.getServletContext();
    WebContext webContext =
        new WebContext(
            JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(
                    new MockHttpServletRequest(servletContext), new MockHttpServletResponse()),
            locale);
    webContext.setVariable("adminSecondFactorRequired", adminSecondFactorRequired);
    return templateEngine.process("kernel/fragments/admin-step-up", Set.of("notice"), webContext);
  }

  @Test
  void aWithheldAdminRoleRendersTheWarningWithTheStepUpSignIn() {
    assertThat(notice(Locale.GERMAN, true))
        .contains("class=\"alert alert-warning\" role=\"status\"")
        .contains("data-testid=\"admin-step-up-notice\"")
        .contains("Deine Administrationsrechte gelten nur nach einer Anmeldung")
        .contains("href=\"/oauth2/authorization/keycloak?step_up=second-factor\"")
        .contains("class=\"btn btn-outline mt-2\"")
        .contains(">Mit zweitem Faktor anmelden</a>");
  }

  @Test
  void theNoticeSpeaksEnglish() {
    assertThat(notice(Locale.ENGLISH, true))
        .contains("Your admin rights apply only after a sign-in with the second factor")
        .contains(">Sign in with the second factor</a>");
  }

  @Test
  void noNoticeWhileTheAdminRoleIsGrantedOrNotHeld() {
    assertThat(notice(Locale.GERMAN, false)).doesNotContain("admin-step-up-notice");
    assertThat(notice(Locale.GERMAN, null)).doesNotContain("admin-step-up-notice");
  }
}
