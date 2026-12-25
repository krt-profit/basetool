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

package de.greluc.krt.profit.basetool.frontend;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import de.greluc.krt.profit.basetool.testsupport.validation.ContainerCascadeRule;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Proves {@link ContainerCascadeRule} rejects the shapes it exists to catch, and only those. */
class ContainerCascadeRuleTest {

  /** An element type a container cascades to. */
  static class Element {}

  /** {@code @Valid} on a list field. */
  static class ListField {
    @Valid private List<Element> elements;
  }

  /** {@code @Valid} on a set field. */
  static class SetField {
    @Valid private Set<Element> elements;
  }

  /** {@code @Valid} on a map field. */
  static class MapField {
    @Valid private Map<String, Element> elements;
  }

  /** {@code @Valid} on an optional field. */
  static class OptionalField {
    @Valid private Optional<Element> element;
  }

  /** {@code @Valid} on an array field. */
  static class ArrayField {
    @Valid private Element[] elements;
  }

  /** {@code @Valid} on a list a method returns. */
  static class ListResult {
    @Valid
    List<Element> elements() {
      return List.of();
    }
  }

  /** {@code @Valid} on a list a method takes. */
  static class ListParameter {
    void accept(@Valid List<Element> elements) {}
  }

  /** {@code @Valid} on a list component of a record. */
  record ListComponent(@Valid List<Element> elements) {}

  /** {@code @Valid} on type arguments and on plain beans. */
  record Accepted(
      List<@Valid Element> elements,
      Map<String, @Valid Element> byName,
      @Valid Element element,
      List<String> names) {}

  @ParameterizedTest
  @ValueSource(
      classes = {
        ListField.class,
        SetField.class,
        MapField.class,
        OptionalField.class,
        ArrayField.class,
        ListResult.class,
        ListParameter.class,
        ListComponent.class
      })
  void validOnTheContainerIsReported(Class<?> type) {
    assertThat(ContainerCascadeRule.violations(new ClassFileImporter().importClasses(type)))
        .isNotEmpty()
        .allSatisfy(violation -> assertThat(violation).contains(type.getSimpleName()));
  }

  @Test
  void validOnTheTypeArgumentOrOnABeanPasses() {
    assertThat(
            ContainerCascadeRule.violations(new ClassFileImporter().importClasses(Accepted.class)))
        .isEmpty();
  }
}
