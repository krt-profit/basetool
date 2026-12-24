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

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.util.ClassUtils;

/**
 * Tells the endpoints of the route tool from every other one, in whichever module they lie
 * (REQ-TRADE-165, REQ-TRADE-168): by their module, by a segment of their address, or by a type of
 * the tool they take or answer with.
 */
final class RouteToolEndpoints {

  private static final String MODULE =
      ClassUtils.getPackageName(RouteToolEndpoints.class.getPackageName()) + ".";

  private static final Set<String> SEGMENTS =
      Set.of("trade-routes", "stop-ratings", "routes", "flight", "flights");

  private RouteToolEndpoints() {}

  static boolean contains(String path, Class<?> controller, Method handler) {
    return isOfTheTool(controller)
        || Arrays.stream(path.split("/", -1)).anyMatch(SEGMENTS::contains)
        || exchangesItsTypes(handler);
  }

  private static boolean exchangesItsTypes(Method handler) {
    Set<Type> seen = new HashSet<>();
    return Stream.concat(
            Stream.of(handler.getGenericReturnType()),
            Arrays.stream(handler.getGenericParameterTypes()))
        .anyMatch(type -> holdsTypeOfTheTool(type, seen));
  }

  private static boolean holdsTypeOfTheTool(Type type, Set<Type> seen) {
    if (!seen.add(type)) {
      return false;
    }
    return switch (type) {
      case Class<?> named when named.isArray() ->
          holdsTypeOfTheTool(named.getComponentType(), seen);
      case Class<?> named ->
          isOfTheTool(named)
              || named.isRecord()
                  && Arrays.stream(named.getRecordComponents())
                      .map(RecordComponent::getGenericType)
                      .anyMatch(part -> holdsTypeOfTheTool(part, seen));
      case ParameterizedType generic ->
          Stream.concat(
                  Stream.of(generic.getRawType()), Arrays.stream(generic.getActualTypeArguments()))
              .anyMatch(part -> holdsTypeOfTheTool(part, seen));
      case GenericArrayType array -> holdsTypeOfTheTool(array.getGenericComponentType(), seen);
      case WildcardType wildcard ->
          Arrays.stream(wildcard.getUpperBounds())
              .anyMatch(bound -> holdsTypeOfTheTool(bound, seen));
      default -> false;
    };
  }

  private static boolean isOfTheTool(Class<?> type) {
    return type.getName().startsWith(MODULE);
  }
}
