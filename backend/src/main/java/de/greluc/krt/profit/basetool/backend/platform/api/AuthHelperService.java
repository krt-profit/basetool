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

package de.greluc.krt.profit.basetool.backend.platform.api;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * The single access point to the {@link SecurityContextHolder} for the current principal and its
 * role checks; direct access elsewhere is forbidden by {@code ArchitectureTest}.
 */
@Service("authHelperService")
@RequiredArgsConstructor
public class AuthHelperService {

  private final RoleHierarchy roleHierarchy;

  /** The authorities of {@link Roles#MEMBER_OR_ABOVE}, used by {@link #isMemberOrAbove()}. */
  private static final Set<String> MEMBER_OR_ABOVE_ROLES =
      Roles.MEMBER_OR_ABOVE.stream().map(Roles::authority).collect(Collectors.toUnmodifiableSet());

  /**
   * Returns the current {@link Authentication}, or empty if no security context is bound, the
   * context contains no authentication, or the authentication is an {@link
   * AnonymousAuthenticationToken}. Callers that explicitly need to inspect the anonymous principal
   * should use {@link #rawAuthentication()}.
   */
  @NotNull
  public Optional<Authentication> currentAuthentication() {
    Authentication auth = rawAuthentication();
    if (auth == null || auth instanceof AnonymousAuthenticationToken) {
      return Optional.empty();
    }
    return Optional.of(auth);
  }

  /**
   * Returns the current authentication including anonymous tokens. Useful for filter/mapper code
   * that wants to distinguish "no authentication at all" from "anonymous principal".
   */
  @Nullable
  public Authentication rawAuthentication() {
    return SecurityContextHolder.getContext().getAuthentication();
  }

  /**
   * Runs work on the current thread under an authentication captured from a request, restoring the
   * thread's previous context afterwards; for background work an admin started (REQ-XCH-034).
   *
   * @param authentication the authentication to act under
   * @param work the work
   */
  public void runAs(@NotNull Authentication authentication, @NotNull Runnable work) {
    SecurityContext previous = SecurityContextHolder.getContext();
    SecurityContext acting = SecurityContextHolder.createEmptyContext();
    acting.setAuthentication(authentication);
    SecurityContextHolder.setContext(acting);
    try {
      work.run();
    } finally {
      SecurityContextHolder.setContext(previous);
    }
  }

  /**
   * Runs work on the current thread without an authentication, restoring the thread's context
   * afterwards; for an act of the system inside a member's request, which the audit and the notices
   * then attribute to the system (REQ-AUDIT-001).
   *
   * @param work the act of the system to run
   */
  public void runAsSystem(@NotNull Runnable work) {
    SecurityContext previous = SecurityContextHolder.getContext();
    SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
    try {
      work.run();
    } finally {
      SecurityContextHolder.setContext(previous);
    }
  }

  /** {@code true} if the current request carries an authenticated, non-anonymous principal. */
  public boolean isAuthenticated() {
    Authentication auth = rawAuthentication();
    return auth != null
        && auth.isAuthenticated()
        && !(auth instanceof AnonymousAuthenticationToken);
  }

  /**
   * Returns whether the current authentication holds {@code role} directly or through the {@link
   * RoleHierarchy}; pass the role with the {@code ROLE_} prefix (e.g. {@code "ROLE_LOGISTICIAN"}).
   */
  public boolean hasReachableRole(@NotNull String role) {
    Authentication auth = rawAuthentication();
    if (auth == null) {
      return false;
    }
    Collection<? extends GrantedAuthority> reachable =
        roleHierarchy.getReachableGrantedAuthorities(auth.getAuthorities());
    return reachable.stream().anyMatch(a -> role.equals(a.getAuthority()));
  }

  /**
   * Returns whether the caller's memberships confer anything (REQ-SEC-015): the current
   * authentication holds {@code KRT Member} directly or through the role hierarchy, or acts on the
   * exchange layer for a member who holds it ({@link Roles#EXCHANGE_KRT_MEMBER_MARKER},
   * REQ-XCH-009). The one check of every membership-derived reach and right.
   *
   * @return {@code true} iff the caller's memberships confer their reach and rights
   */
  public boolean holdsKrtMember() {
    Authentication auth = rawAuthentication();
    return auth != null
        && (hasReachableRole(Roles.authority(Roles.KRT_MEMBER))
            || auth.getAuthorities().stream()
                .anyMatch(a -> Roles.EXCHANGE_KRT_MEMBER_MARKER.equals(a.getAuthority())));
  }

  /**
   * Returns whether the current authentication withholds the caller's stored {@code ADMIN} role
   * because the token attests no second factor (REQ-SEC-082): it carries {@link
   * Roles#ADMIN_SECOND_FACTOR_REQUIRED_MARKER}.
   *
   * @return {@code true} iff a sign-in with the second factor would grant the caller Admin
   */
  public boolean adminSecondFactorRequired() {
    Authentication auth = rawAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER.equals(a.getAuthority()));
  }

  /**
   * Shortcut for {@link #hasReachableRole(String) hasReachableRole("ROLE_LOGISTICIAN")}. Because
   * the role hierarchy declares {@code ROLE_ADMIN > ROLE_LOGISTICIAN}, this returns {@code true}
   * for an admin and for a derived or granted logistician.
   */
  public boolean isLogisticianOrAbove() {
    return hasReachableRole(Roles.authority(Roles.LOGISTICIAN));
  }

  /**
   * Shortcut for {@link #hasReachableRole(String) hasReachableRole("ROLE_ADMIN")}. Returns {@code
   * true} only for principals that carry the admin role directly - the role hierarchy never grants
   * {@code ROLE_ADMIN} downward, so this is a clean "is admin" check.
   */
  public boolean isAdmin() {
    return hasReachableRole(Roles.authority(Roles.ADMIN));
  }

  /**
   * Returns whether the caller is an organisation member or holds an elevated role, evaluated
   * through the {@link RoleHierarchy}.
   *
   * <p>Distinct from authentication: pending or rejected registrations and the ingest gateway are
   * authenticated but not members.
   *
   * @return {@code true} iff the caller reaches one of {@link #MEMBER_OR_ABOVE_ROLES}
   */
  public boolean isMemberOrAbove() {
    Authentication auth = rawAuthentication();
    if (auth == null) {
      return false;
    }
    return roleHierarchy.getReachableGrantedAuthorities(auth.getAuthorities()).stream()
        .anyMatch(a -> MEMBER_OR_ABOVE_ROLES.contains(a.getAuthority()));
  }

  /**
   * Returns the UUID of the currently authenticated user, read through {@code AuthenticatedSubject}
   * so a bearer token and the token-less identity an ingest-gateway call installs (ADR-0129) answer
   * alike. Empty when the request is unauthenticated, anonymous, or the subject is not a UUID
   * (defence-in-depth: a malformed subject should not crash the caller).
   */
  @NotNull
  public Optional<UUID> currentUserId() {
    return AuthenticatedSubject.idOf(currentAuthentication().orElse(null));
  }
}
