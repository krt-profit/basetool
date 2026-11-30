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

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Adds the Keycloak parameters to an OAuth2 authorization request from the parameters of the
 * request that starts the login: {@code ui_locales} from the request locale, {@code prompt=login}
 * for the second-factor step-up (REQ-SEC-082), {@code prompt=none} for a silent SSO probe, and
 * {@code kc_idp_hint=discord} for the Discord sign-in.
 */
final class KeycloakAuthorizationRequestCustomizer {

  /** The request parameter that asks for a step-up sign-in. */
  static final String STEP_UP_PARAMETER = "step_up";

  /**
   * The one {@value #STEP_UP_PARAMETER} value that is honoured: a fresh sign-in, so Keycloak runs
   * the second-factor step an admin's account requires.
   */
  static final String SECOND_FACTOR_STEP_UP = "second-factor";

  /** The OIDC {@code prompt} parameter, read from the request and written to Keycloak. */
  static final String PROMPT_PARAMETER = "prompt";

  /** The {@value #PROMPT_PARAMETER} value of a silent SSO probe. */
  static final String PROMPT_NONE = "none";

  /** The {@value #PROMPT_PARAMETER} value that makes Keycloak authenticate the user again. */
  static final String PROMPT_LOGIN = "login";

  /** The OIDC parameter carrying the login page's language. */
  static final String UI_LOCALES_PARAMETER = "ui_locales";

  /** The request parameter naming the identity provider the user picked. */
  static final String IDP_PARAMETER = "idp";

  /** The {@value #IDP_PARAMETER} value of the Discord sign-in. */
  static final String DISCORD_IDP = "discord";

  /** The Keycloak parameter that skips the login form for one identity provider. */
  static final String KC_IDP_HINT_PARAMETER = "kc_idp_hint";

  /** Not instantiable. */
  private KeycloakAuthorizationRequestCustomizer() {}

  /**
   * Copies the authorization request with the Keycloak parameters the starting request asks for.
   *
   * @param authorizationRequest the request Spring Security resolved, or {@code null} when the
   *     request does not start a login
   * @param request the request that starts the login
   * @return the customised authorization request, or {@code null} for a {@code null} one
   */
  @Contract("null, _ -> null; !null, _ -> !null")
  @Nullable
  static OAuth2AuthorizationRequest customize(
      @Nullable OAuth2AuthorizationRequest authorizationRequest,
      @NotNull HttpServletRequest request) {
    if (authorizationRequest == null) {
      return null;
    }
    Locale locale = RequestContextUtils.getLocale(request);
    Map<String, Object> additionalParameters =
        new HashMap<>(authorizationRequest.getAdditionalParameters());
    additionalParameters.put(UI_LOCALES_PARAMETER, locale.getLanguage());
    String prompt = prompt(request);
    if (prompt != null) {
      additionalParameters.put(PROMPT_PARAMETER, prompt);
    }
    if (DISCORD_IDP.equals(request.getParameter(IDP_PARAMETER))) {
      additionalParameters.put(KC_IDP_HINT_PARAMETER, DISCORD_IDP);
    }
    return OAuth2AuthorizationRequest.from(authorizationRequest)
        .additionalParameters(additionalParameters)
        .build();
  }

  /**
   * The {@code prompt} the login sends to Keycloak; a step-up wins over a silent probe, which could
   * never show the second-factor step.
   *
   * @param request the request that starts the login
   * @return {@value #PROMPT_LOGIN} for exactly {@code step_up=second-factor}, {@value #PROMPT_NONE}
   *     for exactly {@code prompt=none}, otherwise {@code null}
   */
  @Nullable
  private static String prompt(@NotNull HttpServletRequest request) {
    if (SECOND_FACTOR_STEP_UP.equals(request.getParameter(STEP_UP_PARAMETER))) {
      return PROMPT_LOGIN;
    }
    return PROMPT_NONE.equals(request.getParameter(PROMPT_PARAMETER)) ? PROMPT_NONE : null;
  }
}
