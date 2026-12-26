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

package de.greluc.krt.profit.basetool.backend.support;

import de.greluc.krt.profit.basetool.backend.app.api.SecurityConfig;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import org.aopalliance.intercept.MethodInvocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.objenesis.ObjenesisStd;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.DefaultAuthorizationManagerFactory;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.util.SimpleMethodInvocation;

/** Evaluates the {@code @PreAuthorize} of a method alone, with the role hierarchy of the app. */
public final class RoleGates {

  private static final ObjenesisStd OBJENESIS = new ObjenesisStd();

  private static final PreAuthorizeAuthorizationManager MANAGER = manager();

  private RoleGates() {}

  /**
   * Whether the annotation lets an account in.
   *
   * @param method a method with a gate on itself or on its class, which names no bean
   * @param authorities everything the account holds
   * @return whether the gate opens
   * @throws NullPointerException when the method has no gate
   */
  public static boolean granted(@NotNull Method method, @NotNull String... authorities) {
    return granted(method, List.of(), authorities);
  }

  /**
   * Whether the annotation lets an account call a method with these arguments.
   *
   * @param method a method with a gate on itself or on its class, which names no bean
   * @param arguments what the method is called with; {@code null} for one that is left out
   * @param authorities everything the account holds
   * @return whether the gate opens
   * @throws NullPointerException when the method has no gate
   */
  public static boolean granted(
      @NotNull Method method,
      @NotNull List<@Nullable Object> arguments,
      @NotNull String... authorities) {
    Object target = OBJENESIS.newInstance(method.getDeclaringClass());
    Authentication authentication =
        new TestingAuthenticationToken(
            "subject", "n/a", AuthorityUtils.createAuthorityList(authorities));
    return Objects.requireNonNull(
            MANAGER.authorize(
                () -> authentication,
                new SimpleMethodInvocation(target, method, arguments.toArray())),
            () -> method + " has no gate")
        .isGranted();
  }

  private static PreAuthorizeAuthorizationManager manager() {
    DefaultMethodSecurityExpressionHandler handler = new DefaultMethodSecurityExpressionHandler();
    DefaultAuthorizationManagerFactory<MethodInvocation> factory =
        new DefaultAuthorizationManagerFactory<>();
    factory.setRoleHierarchy(SecurityConfig.roleHierarchy());
    handler.setAuthorizationManagerFactory(factory);
    PreAuthorizeAuthorizationManager manager = new PreAuthorizeAuthorizationManager();
    manager.setExpressionHandler(handler);
    return manager;
  }
}
