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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Runs {@code docker/sandbox/seed.sql} on the migrated test schema, in the caller's transaction, as
 * {@code docker/sandbox/seed.sh} runs it on the sandbox (REQ-XCH-029).
 */
final class SandboxSeedScript {

  private static final Path SEED = Path.of("../docker/sandbox/seed.sql");

  /** The psql variable {@code seed.sh} passes the Terms of Use version in. */
  private static final String TERMS_VERSION_VARIABLE = ":'terms_version'";

  /** Non-instantiable static-helper holder. */
  private SandboxSeedScript() {}

  /**
   * Applies the seed with the Terms of Use version filled in from the backend's own properties.
   *
   * @param jdbc the template whose connection joins the caller's transaction
   * @throws IOException when the seed or the properties cannot be read
   */
  static void apply(@NotNull JdbcTemplate jdbc) throws IOException {
    EncodedResource seed =
        new EncodedResource(
            new ByteArrayResource(seedSql().getBytes(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8);
    jdbc.execute(
        (ConnectionCallback<Void>)
            connection -> {
              ScriptUtils.executeSqlScript(connection, seed);
              return null;
            });
  }

  /**
   * Reads the seed with the Terms of Use version filled in, as {@code seed.sh} passes it to psql.
   *
   * @return the seed's statements
   * @throws IOException when the seed or the properties cannot be read
   */
  private static @NotNull String seedSql() throws IOException {
    Properties terms = new Properties();
    try (InputStream in = new ClassPathResource("terms-version.properties").getInputStream()) {
      terms.load(in);
    }
    String version =
        Objects.requireNonNull(terms.getProperty("basetool.terms.version"), "terms version");
    return Files.readString(SEED).replace(TERMS_VERSION_VARIABLE, "'" + version + "'");
  }
}
