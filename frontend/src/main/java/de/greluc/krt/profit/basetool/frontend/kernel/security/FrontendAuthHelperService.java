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

import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Centralised access to the Spring Security {@link SecurityContextHolder} for the frontend's
 * rendering layer, exposing only the predicates it needs (authenticated, anonymous, admin, member
 * or above).
 */
@Service
public class FrontendAuthHelperService {

  private static final Set<String> KRT_MEMBER_OR_ADMIN =
      Set.of(Roles.authority(Roles.KRT_MEMBER), Roles.authority(Roles.ADMIN));

  /**
   * {@code true} if the current request carries an authenticated, non-anonymous principal.
   * Anonymous tokens and missing security contexts both yield {@code false}, matching the backend's
   * {@code AuthHelperService#isAuthenticated()} semantics.
   *
   * @return whether the current request is authenticated.
   */
  public boolean isAuthenticated() {
    Authentication auth = currentAuthentication();
    return auth != null
        && auth.isAuthenticated()
        && !(auth instanceof AnonymousAuthenticationToken);
  }

  /**
   * {@code true} if the current authentication carries the {@code ROLE_ADMIN} authority directly.
   * The frontend does not configure a role hierarchy of its own — the bearer-token relay forwards
   * authorities verbatim — so this is a literal-match check rather than a reachability check.
   *
   * @return whether the current principal is an admin.
   */
  public boolean isAdmin() {
    return Roles.isAdmin(currentAuthentication());
  }

  /**
   * {@code true} if the current authentication carries at least one {@link
   * Roles#MEMBER_AUTHORITIES} authority, i.e. the caller is a registered organisation member or
   * above.
   *
   * <p>Reads the authorities from the request {@link Authentication}, the same source {@code
   * sec:authorize} and {@code @PreAuthorize} use, not from the {@code OidcUser} principal, which
   * does not carry the mapped roles (REQ-SEC-013). Anonymous, missing and role-less callers yield
   * {@code false}.
   *
   * @return whether the current principal is a registered member or above
   */
  public boolean isMemberOrAbove() {
    return holdsAny(Roles.MEMBER_AUTHORITIES);
  }

  /**
   * {@code true} if the backend's gate {@code hasAnyRole('KRT_MEMBER','ADMIN')} admits the caller,
   * which is narrower than {@link #isMemberOrAbove()}.
   *
   * @return whether the current principal holds one of the two roles
   */
  public boolean isKrtMemberOrAdmin() {
    return holdsAny(KRT_MEMBER_OR_ADMIN);
  }

  private boolean holdsAny(@NotNull Set<String> authorities) {
    return isAuthenticated()
        && currentAuthentication().getAuthorities().stream()
            .map(Object::toString)
            .anyMatch(authorities::contains);
  }

  private Authentication currentAuthentication() {
    return SecurityContextHolder.getContext().getAuthentication();
  }
}
