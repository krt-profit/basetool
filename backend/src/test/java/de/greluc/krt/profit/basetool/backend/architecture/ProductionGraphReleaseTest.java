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

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import de.greluc.krt.profit.basetool.architecturefixture.modulith.ModulithFixtureApplication;
import de.greluc.krt.profit.basetool.backend.BackendApplication;
import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/**
 * No test class keeps the production class graph after its last test, read from the compiled test
 * classes: only the {@link #IMPORTERS} build a class importer, no static field keeps the graph, and
 * whoever imports through Spring Modulith empties its caches in an {@code @AfterAll}.
 *
 * <p>The guard sees a static field written in the method that takes the graph, and a static method
 * that takes it and returns an ArchUnit type; any other way to a static field is not seen.
 */
class ProductionGraphReleaseTest {

  /**
   * {@link ModuleSubjects} with the shared production graph, and the classes that import planted
   * fixtures; {@link CacheGuardRulesTest} adds one production class to its own.
   */
  private static final List<String> IMPORTERS =
      List.of(
          "ArchitectureRuleFailureTest",
          "architecture/BankAccessPolicyRulesTest",
          "architecture/CacheGuardRulesTest",
          "architecture/CacheableEntityRulesTest",
          "architecture/DomainMapChecksTest",
          "architecture/GatedSelfInvocationTest",
          "architecture/ListenerAndObserverRulesTest",
          "architecture/MassAssignmentGuardTest",
          "architecture/ModuleSubjects",
          "architecture/StockWriteOwnershipTest",
          "architecture/TenancyGuardTest",
          "architecture/TradeRouteArchitectureTest",
          "architecture/TradeRouteHoldingsRuleTest",
          "architecture/fixture/P4kRunViewFixtures",
          "db/TableOwnershipTest",
          "web/PageCeilingTest");

  private static final String BACKEND = "de/greluc/krt/profit/basetool/backend/";
  private static final String IMPORT =
      "com/tngtech/archunit/core/importer/ClassFileImporter.<init>";
  private static final String GRAPH = BACKEND + "architecture/ModuleSubjects.importBackendMain";
  private static final String MODULES = "org/springframework/modulith/core/ApplicationModules.of(";
  private static final String DOCUMENTER =
      "org/springframework/modulith/docs/Documenter.<init>(Ljava/lang/Class;";
  private static final String RELEASE = BACKEND + "architecture/ModulithGraphs.release(";
  private static final String AFTER_ALL = "Lorg/junit/jupiter/api/AfterAll;";

  private final Map<String, ClassModel> types = new TreeMap<>();

  ProductionGraphReleaseTest() throws IOException {
    try (Stream<Path> files = Files.walk(Path.of("build/classes/java/test"))) {
      for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
        ClassModel type = ClassFile.of().parse(file);
        types.put(type.thisClass().asInternalName().replace(BACKEND, ""), type);
      }
    }
  }

  @AfterAll
  static void releaseTheModulithGraphs() {
    ModulithGraphs.release();
  }

  @Test
  void onlyModuleSubjectsAndTheListedFixtureTestsImportClasses() {
    assertThat(typesThatCall(IMPORT))
        .as(
            "read production classes through ModuleSubjects; add a class that imports planted"
                + " fixtures to IMPORTERS, and remove one that no longer imports")
        .containsExactlyElementsOf(IMPORTERS);
  }

  @Test
  void noStaticMemberHandsTheProductionGraphOn() {
    TreeSet<String> members = new TreeSet<>();
    types.forEach((name, type) ->
        type.methods().forEach(method -> collectHolders(name + ".", method, members)));

    assertThat(members)
        .as("take the graph in the test or in an instance field, not in a static field or method")
        .containsExactly(
            nameOf(Planted.class) + ".CLASSES",
            nameOf(Planted.class) + ".MODULES",
            nameOf(Planted.class) + ".load");
  }

  @Test
  void whoeverImportsThroughModulithReleasesItsCachesAfterTheLastTest() {
    TreeSet<String> importers = typesThatCall(MODULES);
    importers.addAll(typesThatCall(DOCUMENTER));

    assertThat(importers).contains("architecture/ModularityTest");
    assertThat(importers)
        .as("call ModulithGraphs.release() in an @AfterAll of the class that imports")
        .filteredOn(name ->
            types.get(name).methods().stream()
                .noneMatch(method -> calls(method, RELEASE) && isAfterAll(method)))
        .containsExactly(nameOf(Planted.class), nameOf(PlantedDocumenter.class));
  }

  @Test
  void theReleaseEmptiesTheCachesOfModulith() {
    ApplicationModules.of(ModulithFixtureApplication.class, (ImportOption) _ -> true)
        .detectViolations();
    assertThat(ModulithGraphs.held()).isPositive();

    ModulithGraphs.release();

    assertThat(ModulithGraphs.held()).isZero();
  }

  private TreeSet<String> typesThatCall(String callee) {
    TreeSet<String> callers = new TreeSet<>(types.keySet());
    callers.removeIf(
        name -> types.get(name).methods().stream().noneMatch(method -> calls(method, callee)));
    return callers;
  }

  /** Adds each static field assigned next after a graph was taken, and a static loader itself. */
  private static void collectHolders(String owner, MethodModel method, TreeSet<String> members) {
    boolean taken = false;
    for (CodeElement element :
        method.code().stream().flatMap(code -> code.elementStream()).toList()) {
      if (Stream.of(GRAPH, MODULES, DOCUMENTER).anyMatch(callee -> calls(element, callee))) {
        taken = true;
      } else if (element instanceof FieldInstruction put && put.opcode() == Opcode.PUTSTATIC) {
        if (taken) {
          members.add(owner + put.name());
        }
        taken = false;
      }
    }
    String returned = method.methodTypeSymbol().returnType().descriptorString();
    if (method.flags().has(AccessFlag.STATIC)
        && returned.startsWith("Lcom/tngtech/archunit/")
        && calls(method, GRAPH)) {
      members.add(owner + method.methodName());
    }
  }

  private static String nameOf(Class<?> type) {
    return type.getName().replace('.', '/').replace(BACKEND, "");
  }

  private static boolean isAfterAll(MethodModel method) {
    return method.findAttribute(Attributes.runtimeVisibleAnnotations()).stream()
        .flatMap(attribute -> attribute.annotations().stream())
        .anyMatch(annotation -> annotation.className().equalsString(AFTER_ALL));
  }

  private static boolean calls(MethodModel method, String callee) {
    return method.code().stream()
        .flatMap(code -> code.elementStream())
        .anyMatch(element -> calls(element, callee));
  }

  private static boolean calls(CodeElement element, String callee) {
    return element instanceof InvokeInstruction call
        && (call.owner().asInternalName() + "." + call.name() + call.type()).startsWith(callee);
  }

  private static final class Planted {
    static final JavaClasses CLASSES = ModuleSubjects.importBackendMainClasses();
    static final ApplicationModules MODULES = ApplicationModules.of(BackendApplication.class);

    static JavaClasses load() {
      return ModuleSubjects.importBackendMainClasses();
    }
  }

  private static final class PlantedDocumenter {
    static void write() {
      new Documenter(BackendApplication.class).writeDocumentation();
      ModulithGraphs.release();
    }
  }
}
