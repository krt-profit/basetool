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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The database accepts every capability the registry can grant, and no other (REQ-XCH-004). Each
 * migration that adds a capability rewrites the whole list, and only the last one counts.
 */
@SpringBootTest
class ExchangeCapabilityConstraintTest {

  private static final String DEFINITION =
      """
      SELECT pg_get_constraintdef(oid)
      FROM pg_constraint
      WHERE conname = 'ck_exchange_client_capability'
        AND conrelid = 'exchange_client_capability'::regclass
      """;

  /** A string literal of the definition, such as {@code 'exchange.connect'::character varying}. */
  private static final Pattern LITERAL = Pattern.compile("'([^']*)'");

  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void theMigratedListHoldsExactlyTheCapabilitiesOfTheCode() {
    String definition = jdbcTemplate.queryForObject(DEFINITION, String.class);

    Set<String> allowed =
        LITERAL
            .matcher(definition)
            .results()
            .map(literal -> literal.group(1))
            .collect(Collectors.toCollection(TreeSet::new));

    assertThat(allowed)
        .containsExactlyInAnyOrderElementsOf(
            Arrays.stream(ExchangeCapability.values()).map(ExchangeCapability::getScope).toList());
  }
}
