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

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.TradeRouteFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The rules of the trade-route module: its engine core knows no framework (REQ-TRADE-032), one
 * class alone uses ojAlgo (ADR-0472), and no code of the module reaches the UEX client
 * (REQ-TRADE-001). Each rule is proven able to fail on {@link TradeRouteFixtures}.
 */
class TradeRouteArchitectureTest {

  private static final JavaClasses PRODUCTION = ModuleSubjects.importBackendMainClasses();

  private static final JavaClasses FIXTURES =
      new ClassFileImporter().importPackagesOf(TradeRouteFixtures.class);

  private static final String MODULE = ModuleSubjects.BACKEND_PACKAGE + ".traderoute";

  private static final DescribedPredicate<JavaClass> ROUTE_CODE = resideInAPackage(MODULE + "..");

  private static final DescribedPredicate<JavaClass> ENGINE_CORE =
      resideInAPackage(MODULE + ".internal.engine..");

  /**
   * What the core may use: itself, the module's request vocabulary, the catalogue's age band of a
   * price, the JDK and nullity marks.
   */
  private static final DescribedPredicate<JavaClass> CORE_VOCABULARY =
      ENGINE_CORE
          .or(resideInAPackage(MODULE + ".api"))
          .or(type(TradePriceAge.class))
          .or(resideInAnyPackage("java..", "org.jetbrains.annotations..", "lombok.."));

  private static final DescribedPredicate<JavaClass> SOLVER = resideInAPackage("org.ojalgo..");

  @Test
  @DisplayName(
      "the engine core depends on the JDK, the request vocabulary, the solver and itself only")
  void theEngineCoreKnowsNoFramework() {
    assertThat(PRODUCTION.that(ENGINE_CORE)).isNotEmpty();
    frameworkFree(ENGINE_CORE).check(PRODUCTION);
  }

  @Test
  @DisplayName("ojAlgo is used by the linear program alone")
  void ojAlgoStaysBehindTheLinearProgram() {
    ArchRule rule =
        noClasses()
            .that(not(name(MODULE + ".internal.engine.cargo.LinearProgram")))
            .should()
            .dependOnClassesThat(SOLVER)
            .because("the class keeps ojAlgo off a system library (ADR-0472)");

    rule.check(PRODUCTION);
  }

  @Test
  @DisplayName("no code path of the trade-route module reaches the UEX client")
  void noRouteCodeReachesTheUexClient() {
    assertThat(PRODUCTION.that(ROUTE_CODE)).isNotEmpty();
    withoutUexClient(ROUTE_CODE).check(PRODUCTION);
  }

  @ParameterizedTest
  @ValueSource(
      classes = {
        TradeRouteFixtures.PlantedSpringEngine.class,
        TradeRouteFixtures.PlantedJpaEngine.class,
        TradeRouteFixtures.PlantedRedisEngine.class
      })
  @DisplayName("proof: a Spring, JPA or Redis use in the core is reported")
  void aFrameworkUseInTheCoreIsReported(Class<?> planted) {
    assertThat(frameworkFree(belongToAnyOf(planted)).evaluate(FIXTURES).hasViolation()).isTrue();
  }

  @Test
  @DisplayName("proof: a core class within the JDK is not reported")
  void aPlainCoreClassIsNotReported() {
    DescribedPredicate<JavaClass> plain =
        belongToAnyOf(TradeRouteFixtures.PlantedPlainEngine.class);

    assertThat(frameworkFree(plain).evaluate(FIXTURES).hasViolation()).isFalse();
  }

  @Test
  @DisplayName("proof: a route class that reaches the UEX client through a helper is reported")
  void aRouteToTheUexClientIsReported() {
    DescribedPredicate<JavaClass> planted = belongToAnyOf(TradeRouteFixtures.PlantedUexRoute.class);

    assertThat(withoutUexClient(planted).evaluate(FIXTURES).hasViolation()).isTrue();
  }

  private static ArchRule frameworkFree(DescribedPredicate<JavaClass> core) {
    return classes()
        .that(core)
        .should()
        .onlyDependOnClassesThat(
            describe(
                "are the core's own vocabulary",
                target -> CORE_VOCABULARY.or(SOLVER).test(target.getBaseComponentType())))
        .because("the engine is a pure function of its input (REQ-TRADE-032, ADR-0472)");
  }

  private static ArchRule withoutUexClient(DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .transitivelyDependOnClassesThat(belongToAnyOf(UexClient.class))
        .because("a route reads synced data only and never calls UEX (REQ-TRADE-001)");
  }
}
