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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The origin of every kind of part a correction can replace (REQ-P4K-085, REQ-P4K-092). */
class P4kCorrectedOriginsTest {

  /**
   * Finds every record class with an origin of its own below the correctable kinds.
   *
   * @return the classes
   */
  @NotNull
  static Stream<Class<? extends Record>> partsWithAnOrigin() {
    Set<Class<? extends Record>> found = new LinkedHashSet<>();
    Arrays.stream(P4kKind.values())
        .filter(P4kCorrectableKinds::isCorrectable)
        .forEach(kind -> collect(P4kCorrectableKinds.recordClass(kind), found));
    return found.stream()
        .filter(type -> type != P4kSourced.class)
        .filter(type -> component(type, P4kCorrectedOrigins.ORIGIN) != null);
  }

  private static void collect(@NotNull Type type, @NotNull Set<Class<? extends Record>> found) {
    if (type instanceof ParameterizedType parameterized) {
      collect(parameterized.getRawType(), found);
      Arrays.stream(parameterized.getActualTypeArguments())
          .forEach(argument -> collect(argument, found));
    } else if (type instanceof Class<?> c
        && c.isRecord()
        && found.add(c.asSubclass(Record.class))) {
      Arrays.stream(c.getRecordComponents())
          .forEach(component -> collect(component.getGenericType(), found));
    }
  }

  @Test
  void theCorrectableKinds_holdPartsWithAnOrigin() {
    assertThat(partsWithAnOrigin()).hasSizeGreaterThan(10);
  }

  @ParameterizedTest
  @MethodSource("partsWithAnOrigin")
  void aPart_takesItsOriginFromTheOneItReplaces(@NotNull Class<? extends Record> type)
      throws ReflectiveOperationException {
    Record raw = part(type, P4kValueOrigin.UNENCRYPTED);

    assertThat(P4kCorrectedOrigins.carry(part(type, null), raw)).isEqualTo(raw);
    assertThat(P4kCorrectedOrigins.carry(raw, part(type, P4kValueOrigin.ENCRYPTED)))
        .isEqualTo(part(type, P4kValueOrigin.ENCRYPTED));
    assertThat(P4kCorrectedOrigins.carry(raw, null))
        .isEqualTo(part(type, P4kValueOrigin.ENCRYPTED));
  }

  @Nullable
  private static RecordComponent component(@NotNull Class<?> type, @NotNull String name) {
    return Arrays.stream(type.getRecordComponents())
        .filter(component -> component.getName().equals(name))
        .findFirst()
        .orElse(null);
  }

  @NotNull
  private static Record part(@NotNull Class<? extends Record> type, @Nullable P4kValueOrigin origin)
      throws ReflectiveOperationException {
    RecordComponent[] components = type.getRecordComponents();
    Class<?>[] types =
        Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
    Object[] values = Arrays.stream(types).map(component -> blank(component, origin)).toArray();
    return type.getDeclaredConstructor(types).newInstance(values);
  }

  @Nullable
  private static Object blank(@NotNull Class<?> type, @Nullable P4kValueOrigin origin) {
    if (type == P4kValueOrigin.class) {
      return origin;
    }
    return Map.<Class<?>, Object>of(
            List.class,
            List.of(),
            Set.class,
            Set.of(),
            boolean.class,
            false,
            int.class,
            0,
            P4kSourced.class,
            P4kSourced.absent())
        .get(type);
  }
}
