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

import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

/**
 * The {@code User-Agent} the catalogue's reads of outside hosts send: the product, the deployed
 * version and the project's contact URL, so an operator of the read host can tell who asks.
 */
@Component
public class ExternalUserAgent {

  /** The product token. */
  static final String PRODUCT = "ProfitBasetool";

  /** The contact URL the header names. */
  static final String CONTACT_URL = "https://github.com/krt-profit/basetool";

  /** The version the header names when the build carries no build information. */
  static final String UNVERSIONED = "dev";

  /** The header value, fixed at construction. */
  private final String value;

  /**
   * Builds the header from the deployed version.
   *
   * @param buildProperties the build information, absent in a build without it
   */
  public ExternalUserAgent(@NotNull ObjectProvider<BuildProperties> buildProperties) {
    BuildProperties build = buildProperties.getIfAvailable();
    String version =
        build == null || build.getVersion() == null || build.getVersion().isBlank()
            ? UNVERSIONED
            : build.getVersion();
    value = PRODUCT + "/" + version + " (+" + CONTACT_URL + ")";
  }

  /**
   * Returns the header value, e.g. {@code ProfitBasetool/1.29.1
   * (+https://github.com/krt-profit/basetool)}.
   *
   * @return the {@code User-Agent} value
   */
  @NotNull
  public String value() {
    return value;
  }
}
