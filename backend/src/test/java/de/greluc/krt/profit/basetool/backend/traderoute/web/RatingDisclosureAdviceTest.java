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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Every page answer that can hold an aggregate passes the check of REQ-TRADE-125. */
class RatingDisclosureAdviceTest {

  private final RatingDisclosureAdvice advice =
      new RatingDisclosureAdvice(new RatingDisclosure(_ -> _ -> false));

  @Test
  void everyAnswerThatCanHoldAnAggregateIsChecked() {
    List<Method> rated =
        endpoints()
            .filter(method -> holdsRating(method.getGenericReturnType(), new HashSet<>()))
            .toList();

    assertThat(rated)
        .hasSizeGreaterThan(20)
        .allSatisfy(method ->
            assertThat(
                    advice.supports(
                        new MethodParameter(method, -1), JacksonJsonHttpMessageConverter.class))
                .as(method.toString())
                .isTrue());
  }

  @Test
  void theSearchFindsAnAggregateDeepInAnAnswer() {
    assertThat(holdsRating(RouteJob.class, new HashSet<>())).isTrue();
    assertThat(holdsRating(String.class, new HashSet<>())).isFalse();
  }

  @NotNull
  private static Stream<Method> endpoints() {
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    return scanner.findCandidateComponents(RatingDisclosureAdvice.class.getPackageName()).stream()
        .map(found -> ClassUtils.resolveClassName(found.getBeanClassName(), null))
        .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
        .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class));
  }

  private static boolean holdsRating(@NotNull Type type, @NotNull Set<Type> seen) {
    if (type == RatingAggregate.class) {
      return true;
    }
    if (!seen.add(type)) {
      return false;
    }
    if (type instanceof ParameterizedType generic) {
      return Arrays.stream(generic.getActualTypeArguments())
          .anyMatch(argument -> holdsRating(argument, seen));
    }
    return type instanceof Class<?> plain
        && plain.isRecord()
        && Arrays.stream(plain.getRecordComponents())
            .map(RecordComponent::getGenericType)
            .anyMatch(component -> holdsRating(component, seen));
  }
}
