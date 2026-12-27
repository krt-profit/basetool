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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the static fields through which a test class keeps the production class graph reachable for
 * the life of the test JVM, read from the compiled test classes without loading them.
 *
 * <p>A graph field is an ArchUnit or Modulith domain object, or a {@code java.util} type of one. It
 * holds the production graph when its class's initializer reaches a production import, through any
 * method it calls and any class it initializes, and it may hold it when it is not final.
 */
final class ProductionGraphHolders {

  /** The import option every import of production classes sets and no fixture import does. */
  private static final String PRODUCTION_IMPORT =
      "com/tngtech/archunit/core/importer/ImportOption$Predefined.DO_NOT_INCLUDE_TESTS";

  /** Modulith's import of an application's classes. */
  static final String MODULITH_IMPORT = "org/springframework/modulith/core/ApplicationModules.of";

  /** The release of the graphs Modulith caches. */
  static final String MODULITH_RELEASE =
      "de/greluc/krt/profit/basetool/backend/architecture/ModulithGraphs.release";

  private static final String INITIALIZER = "<clinit>";

  private static final String GRAPH_TYPE =
      "L(com/tngtech/archunit/core/domain/Java|org/springframework/modulith/core/)";

  private static final Pattern GRAPH_FIELD =
      Pattern.compile("^(" + GRAPH_TYPE + "|Ljava/util/.*" + GRAPH_TYPE + ").*");

  private final List<ClassModel> classes;

  /** The members each method calls or reads itself, by {@code package/Class.member}. */
  private final Map<String, Set<String>> uses = new HashMap<>();

  private ProductionGraphHolders(@NotNull List<ClassModel> classes) {
    this.classes = classes;
    classes.forEach(this::readUses);
  }

  /**
   * Reads every compiled class below a directory.
   *
   * @param classesRoot the root of the compiled test classes
   * @return the holders of those classes
   * @throws IOException when the directory or a class file cannot be read
   */
  static @NotNull ProductionGraphHolders of(@NotNull Path classesRoot) throws IOException {
    try (Stream<Path> files = Files.walk(classesRoot)) {
      return new ProductionGraphHolders(
          files
              .filter(file -> file.toString().endsWith(".class"))
              .map(ProductionGraphHolders::parse)
              .toList());
    }
  }

  /**
   * Counts the classes read.
   *
   * @return the number of class files
   */
  int classCount() {
    return classes.size();
  }

  /**
   * Lists the static fields that keep the production graph.
   *
   * @return the fields as {@code package/Class.field}, sorted
   */
  @NotNull
  @Unmodifiable
  List<String> fields() {
    return classes.stream()
        .flatMap(type ->
            type.fields().stream()
                .filter(field -> holds(type, field))
                .map(field -> key(type, field.fieldName().stringValue())))
        .sorted()
        .toList();
  }

  /**
   * Lists the classes whose code calls a method itself.
   *
   * @param method the method as {@code package/Class.method}
   * @return the internal names of the calling top-level or nested classes, sorted
   */
  @NotNull
  @Unmodifiable
  List<String> callersOf(@NotNull String method) {
    return uses.entrySet().stream()
        .filter(entry -> entry.getValue().contains(method))
        .map(entry -> ownerOf(entry.getKey()))
        .distinct()
        .sorted()
        .toList();
  }

  private boolean holds(ClassModel type, FieldModel field) {
    return field.flags().has(AccessFlag.STATIC)
        && GRAPH_FIELD.matcher(genericType(field)).matches()
        && (!field.flags().has(AccessFlag.FINAL) || initializerImportsProduction(type));
  }

  private boolean initializerImportsProduction(ClassModel type) {
    Set<String> seen = new HashSet<>();
    Deque<String> open = new ArrayDeque<>(List.of(key(type, INITIALIZER)));
    while (!open.isEmpty()) {
      String member = open.pop();
      if (member.equals(PRODUCTION_IMPORT) || member.equals(MODULITH_IMPORT)) {
        return true;
      }
      if (seen.add(member)) {
        open.addAll(uses.getOrDefault(member, Set.of()));
        open.add(ownerOf(member) + "." + INITIALIZER);
      }
    }
    return false;
  }

  private void readUses(ClassModel type) {
    for (MethodModel method : type.methods()) {
      Set<String> used =
          uses.computeIfAbsent(key(type, method.methodName().stringValue()), _ -> new HashSet<>());
      method.code().ifPresent(code -> addUses(code, used));
    }
  }

  private static void addUses(CodeModel code, Set<String> used) {
    for (CodeElement element : code) {
      switch (element) {
        case FieldInstruction read ->
            used.add(read.owner().asInternalName() + "." + read.name().stringValue());
        case InvokeInstruction call ->
            used.add(call.owner().asInternalName() + "." + call.name().stringValue());
        case InvokeDynamicInstruction call ->
            call.bootstrapArgs().stream()
                .filter(DirectMethodHandleDesc.class::isInstance)
                .map(DirectMethodHandleDesc.class::cast)
                .forEach(handle -> used.add(internalName(handle) + "." + handle.methodName()));
        default -> {}
      }
    }
  }

  private static String internalName(DirectMethodHandleDesc handle) {
    String descriptor = handle.owner().descriptorString();
    return descriptor.substring(1, descriptor.length() - 1);
  }

  private static String genericType(FieldModel field) {
    return field
        .findAttribute(Attributes.signature())
        .map(signature -> signature.signature().stringValue())
        .orElseGet(() -> field.fieldType().stringValue());
  }

  private static String ownerOf(String member) {
    return member.substring(0, member.lastIndexOf('.'));
  }

  private static String key(ClassModel type, String member) {
    return type.thisClass().asInternalName() + "." + member;
  }

  private static ClassModel parse(Path file) {
    try {
      return ClassFile.of().parse(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
