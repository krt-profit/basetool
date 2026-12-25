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

package de.greluc.krt.profit.basetool.backend.architecture;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.core.domain.properties.HasName.AndFullName.Predicates.fullNameMatching;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchRule;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What the Basetool holds of a member's routes reaches the exchange through one class, which checks
 * the loadouts and hangar ships in it (REQ-TXCH-002).
 */
class TradeRouteHoldingsRuleTest {

  private static final String HOLDINGS = ".*\\.exchange\\.internal\\.TradeRouteHoldings";

  private static final List<Held> HELD =
      List.of(
          new Held(RoutePlanning.class, "read|requestOf"),
          new Held(MemberSavedRoutes.class, "read|lock|list"),
          new Held(MemberFlights.class, "read|lock|history|ended"));

  @Test
  void onlyTheHoldingsReadWhatTheBasetoolHoldsOfARoute() {
    HELD.forEach(
        held -> readsOutside(HOLDINGS, held).check(ModuleSubjects.importBackendMainClasses()));
  }

  @Test
  void theRuleFindsEachOfTheReads() {
    assertThat(HELD)
        .allSatisfy(held ->
            assertThat(
                    readsOutside("nothing", held)
                        .evaluate(ModuleSubjects.importBackendMainClasses())
                        .getFailureReport()
                        .getDetails())
                .hasSize(held.methods().split("\\|").length)
                .allSatisfy(found -> assertThat(found).contains("TradeRouteHoldings")));
  }

  private static ArchRule readsOutside(String allowed, Held held) {
    DescribedPredicate<JavaCall<?>> reads =
        target(owner(type(held.port()))).and(target(nameMatching(held.methods())));
    DescribedPredicate<JavaClass> others =
        DescribedPredicate.not(fullNameMatching(allowed)).forSubtype();
    return noClasses()
        .that()
        .resideInAPackage("..exchange..")
        .and(others)
        .should()
        .callMethodWhere(reads);
  }

  /**
   * A port that reads what a member has.
   *
   * @param port the port
   * @param methods its reads, as a pattern
   */
  private record Held(Class<?> port, String methods) {}
}
