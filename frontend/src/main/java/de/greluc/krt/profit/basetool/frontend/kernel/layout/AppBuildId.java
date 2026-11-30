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

package de.greluc.krt.profit.basetool.frontend.kernel.layout;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.info.BuildProperties;

/**
 * Derives the opaque identifier of the running build: it tells two builds apart without naming
 * their version, so every answer and every page may carry it, signed in or not (REQ-FE-042).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AppBuildId {

  /**
   * The identifier without build info, as in sliced web-MVC tests that skip {@code
   * ProjectInfoAutoConfiguration} and in local runs that package no build info.
   */
  static final String FALLBACK_ID = "dev";

  /** Hex digits kept of the SHA-256 digest: 64 bits, so two builds never share one. */
  private static final int ID_HEX_DIGITS = 16;

  /**
   * Derives the identifier from the build's {@code version} and {@code time}: the first {@value
   * #ID_HEX_DIGITS} hex digits of their SHA-256, else {@link #FALLBACK_ID} when there is no build
   * info or it names neither.
   *
   * @param buildProperties the build info; {@code null} when the context has none
   * @return the identifier, never blank
   */
  @NotNull
  public static String of(@Nullable BuildProperties buildProperties) {
    if (buildProperties == null) {
      return FALLBACK_ID;
    }
    String version = buildProperties.getVersion();
    Instant time = buildProperties.getTime();
    if ((version == null || version.isBlank()) && time == null) {
      return FALLBACK_ID;
    }
    byte[] digest = sha256(version + "|" + time);
    return HexFormat.of().formatHex(digest).substring(0, ID_HEX_DIGITS);
  }

  @NotNull
  private static byte[] sha256(@NotNull String source) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform must provide SHA-256", e);
    }
  }
}
