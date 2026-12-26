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

package de.greluc.krt.profit.basetool.testsupport.validation;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaParameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import org.jetbrains.annotations.NotNull;

/**
 * Rule that {@code @Valid} sits on the type argument of a container, {@code List<@Valid X>}, and
 * never on the container itself (REQ-API-003); Hibernate Validator logs HV000271 for the latter.
 */
public final class ContainerCascadeRule {

  private static final String VALID = "jakarta.validation.Valid";

  private static final List<Class<?>> CONTAINER_TYPES =
      List.of(Iterable.class, Map.class, Optional.class);

  /** Non-instantiable holder of the rule. */
  private ContainerCascadeRule() {}

  /**
   * Finds every field, method result and parameter whose container type carries {@code @Valid}.
   *
   * @param classes the imported production classes
   * @return one message per violation, sorted; empty when the rule holds
   */
  public static @NotNull List<String> violations(@NotNull JavaClasses classes) {
    TreeSet<String> out = new TreeSet<>();
    for (JavaClass type : classes) {
      for (JavaField field : type.getFields()) {
        if (field.isAnnotatedWith(VALID) && isContainer(field.getRawType())) {
          out.add("field " + field.getFullName());
        }
      }
      for (JavaCodeUnit codeUnit : type.getCodeUnits()) {
        if (codeUnit.isAnnotatedWith(VALID) && isContainer(codeUnit.getRawReturnType())) {
          out.add("result of " + codeUnit.getFullName());
        }
        for (JavaParameter parameter : codeUnit.getParameters()) {
          if (parameter.isAnnotatedWith(VALID) && isContainer(parameter.getRawType())) {
            out.add("parameter " + parameter.getIndex() + " of " + codeUnit.getFullName());
          }
        }
      }
    }
    return new ArrayList<>(out);
  }

  /**
   * Whether Hibernate Validator treats a type as a container of cascadable elements.
   *
   * @param type the raw type of the annotated element
   * @return {@code true} for an array, an {@link Iterable}, a {@link Map} or an {@link Optional}
   */
  private static boolean isContainer(@NotNull JavaClass type) {
    return type.isArray() || CONTAINER_TYPES.stream().anyMatch(type::isAssignableTo);
  }
}
