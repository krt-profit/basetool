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

package de.greluc.krt.profit.basetool.frontend.kernel.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

/**
 * Unit tests for {@link KeycloakAuthorizationRequestCustomizer}: the step-up adds {@code
 * prompt=login} for exactly {@code step_up=second-factor} (REQ-SEC-082), and the language, the
 * silent SSO probe and the Discord hint keep their parameters.
 */
class KeycloakAuthorizationRequestCustomizerTest {

  /**
   * An authorization request as Spring Security resolves it, with one parameter of its own.
   *
   * @return the resolved request
   */
  private static OAuth2AuthorizationRequest resolved() {
    return OAuth2AuthorizationRequest.authorizationCode()
        .authorizationUri("https://keycloak.example.test/realms/test/protocol/openid-connect/auth")
        .clientId("basetool-frontend")
        .redirectUri("https://basetool.example.test/login/oauth2/code/keycloak")
        .state("state-1")
        .additionalParameters(Map.of("nonce", "nonce-1"))
        .build();
  }

  /**
   * A login-starting request in German with the given query parameters.
   *
   * @param parameters alternating parameter names and values
   * @return the request
   */
  private static MockHttpServletRequest login(String... parameters) {
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/oauth2/authorization/keycloak");
    request.addPreferredLocale(Locale.GERMAN);
    for (int i = 0; i < parameters.length; i += 2) {
      request.addParameter(parameters[i], parameters[i + 1]);
    }
    return request;
  }

  /**
   * Customises {@link #resolved()} for a request and returns its additional parameters.
   *
   * @param request the login-starting request
   * @return the parameters sent to Keycloak besides the standard ones
   */
  private static Map<String, Object> parametersFor(MockHttpServletRequest request) {
    OAuth2AuthorizationRequest customised =
        KeycloakAuthorizationRequestCustomizer.customize(resolved(), request);
    assertThat(customised).isNotNull();
    return customised.getAdditionalParameters();
  }

  @Test
  void theSecondFactorStepUpAsksKeycloakToAuthenticateAgain() {
    assertThat(parametersFor(login("step_up", "second-factor")))
        .containsEntry("prompt", "login")
        .containsEntry("ui_locales", "de")
        .containsEntry("nonce", "nonce-1");
  }

  /** The redirect to Keycloak carries the prompt, not only the request object. */
  @Test
  void theStepUpPromptReachesTheRedirectUri() {
    OAuth2AuthorizationRequest customised =
        KeycloakAuthorizationRequestCustomizer.customize(
            resolved(), login("step_up", "second-factor"));

    assertThat(customised).isNotNull();
    assertThat(customised.getAuthorizationRequestUri()).contains("prompt=login");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "Second-Factor", "second-factor ", "otp", "login", "true"})
  void anyOtherStepUpValueAddsNoPrompt(String value) {
    assertThat(parametersFor(login("step_up", value))).doesNotContainKey("prompt");
  }

  @Test
  void aPlainLoginAddsNoPrompt() {
    assertThat(parametersFor(login()))
        .doesNotContainKey("prompt")
        .doesNotContainKey("kc_idp_hint")
        .containsEntry("ui_locales", "de");
  }

  /** A forwarded {@code prompt=login} is not honoured; only the step-up parameter asks for it. */
  @Test
  void aForwardedPromptLoginIsNotHonoured() {
    assertThat(parametersFor(login("prompt", "login"))).doesNotContainKey("prompt");
  }

  @Test
  void theSilentSsoProbeKeepsPromptNone() {
    assertThat(parametersFor(login("prompt", "none"))).containsEntry("prompt", "none");
  }

  /** A silent probe could never show the second-factor step, so the step-up wins. */
  @Test
  void theStepUpWinsOverASilentProbe() {
    assertThat(parametersFor(login("prompt", "none", "step_up", "second-factor")))
        .containsEntry("prompt", "login");
  }

  @Test
  void theDiscordSignInKeepsItsIdentityProviderHint() {
    assertThat(parametersFor(login("idp", "discord", "step_up", "second-factor")))
        .containsEntry("kc_idp_hint", "discord")
        .containsEntry("prompt", "login");
  }

  @Test
  void noResolvedRequestStaysNone() {
    MockHttpServletRequest request = login("step_up", "second-factor");

    assertThat(KeycloakAuthorizationRequestCustomizer.customize(null, request)).isNull();
  }
}
