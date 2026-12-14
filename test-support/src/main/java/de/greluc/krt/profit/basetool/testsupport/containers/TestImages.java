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

package de.greluc.krt.profit.basetool.testsupport.containers;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Container images the Testcontainers integration tests start, pinned to what production runs.
 *
 * <p>{@code TestImagesTest} fails unless {@code docker-compose.yml} and the generated Quadlet unit
 * name the same reference.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TestImages {

  /**
   * The production Redis image: the {@code 8-alpine} tag pinned to its multi-arch index digest, as
   * {@code docker-compose.yml} and the Redis Quadlet unit declare it. The tag is kept beside the
   * digest for the reader; the digest is what Docker resolves.
   */
  public static final String REDIS =
      "redis:8-alpine@sha256:7c001f908c1ff6b7cb87fabf75dce17abea4de0f4a4a1e26d94a43a7c2a4ddb2";

  /**
   * The production PostgreSQL image: the {@code 18-alpine} tag pinned to its multi-arch index
   * digest, as {@code docker-compose.yml} and the database Quadlet units declare it. The
   * Testcontainers JDBC URL cannot carry a digest, so the backend's test-classpath image-name
   * substitutor maps the URL's {@code postgres:18-alpine} onto this reference.
   */
  public static final String POSTGRES =
      "postgres:18-alpine@sha256:160c9d77c84f677c94b26bd4756374f9e5a482a2d225b727776e4d8ad864bf58";
}
