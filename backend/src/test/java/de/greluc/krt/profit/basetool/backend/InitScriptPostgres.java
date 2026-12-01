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

package de.greluc.krt.profit.basetool.backend;

import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrationCommand;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * PostgreSQL containers of the production image whose database the shipped init scripts set up as a
 * service database's is (REQ-DATA-050, REQ-DATA-051), and the one-shot step that migrates it as the
 * owner role.
 *
 * <p>Every container runs with {@code fsync} off and {@code pg_stat_statements} preloaded, so the
 * statement statistics the init scripts keep passwords out of are recorded.
 */
public final class InitScriptPostgres {

  /** The directory the image's entrypoint runs the init scripts from; they stay there. */
  public static final String INIT_DIRECTORY = "/docker-entrypoint-initdb.d/";

  /** The init scripts that create the owner role and the backend's extensions, in their order. */
  public static final @Unmodifiable List<String> OWNER_INIT_SCRIPTS =
      List.of("10-service-owner.sql", "20-backend-extensions.sql");

  /**
   * The init scripts {@code db-backend} mounts, in their order: {@link #OWNER_INIT_SCRIPTS}, then
   * the DML-only runtime role.
   */
  public static final @Unmodifiable List<String> BACKEND_INIT_SCRIPTS =
      Stream.concat(OWNER_INIT_SCRIPTS.stream(), Stream.of("30-backend-runtime-role.sql")).toList();

  private static final Path INIT_SCRIPTS = Path.of("../docker/postgres/initdb");

  private InitScriptPostgres() {}

  /**
   * A login the init scripts create from the container's environment.
   *
   * @param user the role name
   * @param password the role's password
   */
  public record Login(@NotNull String user, @NotNull String password) {}

  /**
   * Builds a container whose init scripts create the owner role and the backend's extensions only.
   *
   * @param owner the owner role's login
   * @return the container, not yet started
   */
  public static @NotNull PostgreSQLContainer withOwnerRole(@NotNull Login owner) {
    return withOwner(container(OWNER_INIT_SCRIPTS), owner);
  }

  /**
   * Builds a container set up as {@code db-backend}: the init scripts create the owner role, the
   * backend's extensions and the DML-only runtime role.
   *
   * @param owner the owner role's login
   * @param app the runtime role's login
   * @return the container, not yet started
   */
  public static @NotNull PostgreSQLContainer withRuntimeRole(
      @NotNull Login owner, @NotNull Login app) {
    return withOwner(container(BACKEND_INIT_SCRIPTS), owner)
        .withEnv("DB_APP_USER", app.user())
        .withEnv("DB_APP_PASSWORD", app.password());
  }

  /**
   * Migrates a started container's database through the one-shot migration step, logged in as the
   * owner role.
   *
   * @param postgres the started container
   * @param owner the owner role's login
   * @return the step's exit code, {@code 0} once every migration is applied
   */
  public static int migrateAsOwner(@NotNull PostgreSQLContainer postgres, @NotNull Login owner) {
    return DatabaseMigrationCommand.run(
        "--spring.datasource.url=" + postgres.getJdbcUrl(),
        "--spring.datasource.username=" + owner.user(),
        "--spring.datasource.password=" + owner.password());
  }

  private static PostgreSQLContainer withOwner(PostgreSQLContainer container, Login owner) {
    return container
        .withEnv("DB_OWNER_USER", owner.user())
        .withEnv("DB_OWNER_PASSWORD", owner.password());
  }

  private static PostgreSQLContainer container(List<String> initScripts) {
    PostgreSQLContainer container =
        new PostgreSQLContainer(
                DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"))
            .withCommand(
                "postgres", "-c", "fsync=off", "-c", "shared_preload_libraries=pg_stat_statements");
    for (String script : initScripts) {
      container.withCopyFileToContainer(
          MountableFile.forHostPath(INIT_SCRIPTS.resolve(script)), INIT_DIRECTORY + script);
    }
    return container;
  }
}
