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

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.greluc.krt.profit.basetool.architecturefixture.modulith.ModulithFixtureApplication;
import de.greluc.krt.profit.basetool.backend.BackendApplication;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** No test class keeps the production class graph reachable after its last test. */
class ProductionGraphReleaseTest {

  private static final Path TEST_CLASSES = Path.of("build/classes/java/test");

  private static final int TEST_CLASS_FLOOR = 2000;

  private static final String SELF = ProductionGraphReleaseTest.class.getName().replace('.', '/');

  @Test
  void noTestClassKeepsTheProductionGraphInAStaticField() throws IOException {
    ProductionGraphHolders holders = ProductionGraphHolders.of(TEST_CLASSES);

    assertThat(holders.classCount()).isGreaterThanOrEqualTo(TEST_CLASS_FLOOR);
    assertThat(holders.fields().stream().filter(field -> !field.startsWith(SELF)))
        .as("read the graph through ModuleSubjects per test or in an instance field")
        .isEmpty();
  }

  @Test
  void everyClassThatImportsThroughModulithReleasesItsCaches() throws IOException {
    ProductionGraphHolders holders = ProductionGraphHolders.of(TEST_CLASSES);

    assertThat(holders.callersOf(ProductionGraphHolders.MODULITH_IMPORT))
        .contains(SELF + "$Module");
    assertThat(
            holders.callersOf(ProductionGraphHolders.MODULITH_IMPORT).stream()
                .filter(type -> !type.startsWith(SELF)))
        .isNotEmpty()
        .isSubsetOf(holders.callersOf(ProductionGraphHolders.MODULITH_RELEASE));
  }

  @Test
  void reportsEveryShapeOfAStaticHolder() throws IOException {
    assertThat(
            ProductionGraphHolders.of(TEST_CLASSES).fields().stream()
                .filter(field -> field.startsWith(SELF)))
        .containsExactly(
            SELF + "$Direct.CLASSES",
            SELF + "$Late.classes",
            SELF + "$Linked.CLASSES",
            SELF + "$Module.MODULES",
            SELF + "$Partial.KERNEL",
            SELF + "$Selected.SUBJECTS");
  }

  @Test
  void theReleaseEmptiesTheCachesOfModulith() {
    ApplicationModules.of(ModulithFixtureApplication.class, (ImportOption) _ -> true)
        .detectViolations();
    assertThat(ModulithGraphs.held()).isPositive();

    ModulithGraphs.release();

    assertThat(ModulithGraphs.held()).isZero();
  }

  private static final class Direct {
    private static final JavaClasses CLASSES = ModuleSubjects.importBackendMainClasses();
  }

  private static final class Late {
    private static JavaClasses classes;
  }

  private static final class Linked {
    private static final JavaClasses CLASSES = Direct.CLASSES;
  }

  private static final class Module {
    private static final ApplicationModules MODULES =
        ApplicationModules.of(BackendApplication.class);
  }

  private static final class Partial {
    private static final JavaClasses KERNEL =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ModuleSubjects.BACKEND_PACKAGE + ".kernel");
  }

  private static final class Selected {
    private static final List<JavaClass> SUBJECTS = select();

    private static List<JavaClass> select() {
      return ModuleSubjects.subjects(ModuleSubjects.importBackendMainClasses());
    }
  }
}
