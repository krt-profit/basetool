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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.AttributeMapping;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.metamodel.mapping.EmbeddableValuedModelPart;
import org.hibernate.metamodel.mapping.PluralAttributeMapping;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The import reads from the mapping how long a text a column holds ({@link P4kColumnLimits}), so
 * every text column of the catalogue is mapped with the length it has in the schema (REQ-P4K-003).
 */
@SpringBootTest
class P4kColumnLengthTest {

  /** The package of the catalogue's entities. */
  private static final String CATALOGUE =
      P4kColumnLimits.class.getPackageName().replaceFirst("\\.internal$", ".");

  /** A length no bounded text column of the catalogue has. */
  private static final int UNBOUNDED = 100_000;

  @Autowired private EntityManagerFactory entityManagerFactory;
  @Autowired private JdbcTemplate jdbc;

  /**
   * A mapped text column.
   *
   * @param mapped the entity or embeddable
   * @param name the table and the column
   * @param column the column
   */
  private record TextColumn(
      @NotNull Class<?> mapped, @NotNull String name, @NotNull String column) {}

  @Test
  void everyTextColumnOfTheCatalogue_isMappedWithTheLengthItHasInTheSchema() {
    Map<String, Integer> lengths = lengths();
    List<TextColumn> columns = columns();

    List<String> wrong =
        columns.stream()
            .filter(column -> lengths.containsKey(column.name()))
            .filter(column -> !isMappedWith(column, lengths.get(column.name())))
            .map(column -> column.name() + " " + lengths.get(column.name()))
            .toList();

    assertThat(columns)
        .extracting(TextColumn::name)
        .contains(
            "game_item.p4k_type",
            "game_contract.description",
            "game_contract_fixed_reward.currency",
            "blueprint_requirement_modifier.property_key",
            "ship_type_rsi_identity.slug")
        .hasSizeGreaterThan(200);
    assertThat(wrong).isEmpty();
  }

  private static boolean isMappedWith(@NotNull TextColumn column, int length) {
    P4kColumnLimits limits = P4kColumnLimits.of(column.mapped());
    return limits.holds(column.column(), "x".repeat(length))
        && (length == UNBOUNDED || !limits.holds(column.column(), "x".repeat(length + 1)));
  }

  /** Reads the length of every text column, {@link #UNBOUNDED} for one without a limit. */
  @NotNull
  private Map<String, Integer> lengths() {
    Map<String, Integer> lengths = new TreeMap<>();
    jdbc.query(
        "SELECT table_name || '.' || column_name, coalesce(character_maximum_length, ?)"
            + " FROM information_schema.columns WHERE table_schema = current_schema()"
            + " AND data_type IN ('text', 'character varying')",
        row -> {
          lengths.put(row.getString(1), row.getInt(2));
        },
        UNBOUNDED);
    return lengths;
  }

  @NotNull
  private List<TextColumn> columns() {
    List<TextColumn> columns = new ArrayList<>();
    entityManagerFactory
        .unwrap(SessionFactoryImplementor.class)
        .getMappingMetamodel()
        .forEachEntityDescriptor(entity -> {
          Class<?> mapped = entity.getMappedClass();
          if (mapped.getName().startsWith(CATALOGUE)) {
            entity.forEachAttributeMapping(attribute -> collect(mapped, attribute, columns));
          }
        });
    return columns;
  }

  /** Records a text column, descending into embedded values and lists of embeddables. */
  private static void collect(
      @NotNull Class<?> mapped,
      @NotNull AttributeMapping attribute,
      @NotNull List<TextColumn> columns) {
    if (attribute instanceof PluralAttributeMapping plural
        && plural.getElementDescriptor() instanceof EmbeddableValuedModelPart element) {
      collectEmbedded(element, columns);
    } else if (attribute instanceof EmbeddableValuedModelPart embedded) {
      embedded
          .getEmbeddableTypeDescriptor()
          .forEachAttributeMapping(part -> collect(mapped, part, columns));
    } else if (attribute instanceof BasicValuedModelPart part
        && attribute.getJavaType().getJavaTypeClass() == String.class) {
      String column = part.getSelectionExpression();
      columns.add(
          new TextColumn(mapped, part.getContainingTableExpression() + "." + column, column));
    }
  }

  private static void collectEmbedded(
      @NotNull EmbeddableValuedModelPart embedded, @NotNull List<TextColumn> columns) {
    Class<?> mapped = embedded.getEmbeddableTypeDescriptor().getMappedJavaType().getJavaTypeClass();
    embedded
        .getEmbeddableTypeDescriptor()
        .forEachAttributeMapping(attribute -> collect(mapped, attribute, columns));
  }
}
