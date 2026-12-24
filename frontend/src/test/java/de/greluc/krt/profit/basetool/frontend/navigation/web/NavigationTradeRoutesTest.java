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

package de.greluc.krt.profit.basetool.frontend.navigation.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationAccess;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationEntry;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationFlag;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationGate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every page of the route tool in the navigation, the quick access included, shows only to a member
 * and only while the tool is on (REQ-TRADE-165, REQ-TRADE-168).
 */
class NavigationTradeRoutesTest {

  private static final Set<NavigationFlag> ALL_BUT_THE_TOOL =
      EnumSet.complementOf(EnumSet.of(NavigationFlag.TRADE_ROUTES));

  @Test
  void noRegisteredPageOfTheToolIsOpen() {
    assertThat(openPages(new NavigationRegistry().entries().stream())).isEmpty();
  }

  @Test
  void aPageThatForgetsTheSwitchOrTheMemberRoleIsFound() {
    NavigationGate member = NavigationGate.anyRole(Roles.KRT_MEMBER, Roles.ADMIN);

    assertThat(
            openPages(
                Stream.of(
                    page("traderoutes.closed", member.andRequires(NavigationFlag.TRADE_ROUTES)),
                    page("traderoutes.always", NavigationGate.ALWAYS),
                    page("traderoutes.noswitch", member),
                    page(
                        "traderoutes.norole",
                        NavigationGate.requires(NavigationFlag.TRADE_ROUTES)))))
        .containsExactly("traderoutes.always", "traderoutes.noswitch", "traderoutes.norole");
  }

  private static List<String> openPages(Stream<NavigationEntry> entries) {
    NavigationAccess switchedOff =
        new NavigationAccess(Set.of(Roles.KRT_MEMBER, Roles.ADMIN), ALL_BUT_THE_TOOL, true);
    NavigationAccess bankOnly =
        new NavigationAccess(
            Set.of(Roles.BANK_EMPLOYEE), EnumSet.allOf(NavigationFlag.class), true);
    return entries
        .filter(entry -> entry.href().startsWith("/trade-routes"))
        .filter(entry -> entry.gate().permits(switchedOff) || entry.gate().permits(bankOnly))
        .map(NavigationEntry::key)
        .toList();
  }

  private static NavigationEntry page(String key, NavigationGate gate) {
    return new NavigationEntry(
        key,
        "/trade-routes/saved",
        "nav.materials",
        null,
        null,
        null,
        null,
        gate,
        Set.of(),
        Set.of());
  }
}
