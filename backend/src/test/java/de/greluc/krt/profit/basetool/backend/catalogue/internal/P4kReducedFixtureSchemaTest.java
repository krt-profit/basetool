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

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Every reduced test fixture is a document of the vendored schema of p4kx 0.5.6 (REQ-P4K-003), so
 * the tests read what a real export can hold.
 */
class P4kReducedFixtureSchemaTest {

  /** The vendored schema of the reduced catalogue. */
  private static final String SCHEMA = "/p4k/basetool-catalog-reduced.schema.json";

  @ParameterizedTest
  @ValueSource(strings = {P4kTestCatalogues.FIXTURE, P4kTestCatalogues.REDUCED_FIXTURE})
  void theFixture_validatesAgainstTheVendoredSchema(@NotNull String fixture) {
    List<Error> errors =
        SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
            .getSchema(text(SCHEMA), InputFormat.JSON)
            .validate(text(fixture), InputFormat.JSON);

    assertThat(errors).isEmpty();
  }

  /**
   * Reads a test resource as text.
   *
   * @param resource the classpath location
   * @return its UTF-8 text
   */
  @NotNull
  private static String text(@NotNull String resource) {
    return new String(P4kTestCatalogues.resourceBytes(resource), StandardCharsets.UTF_8);
  }
}
