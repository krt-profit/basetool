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

import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes the deployed version ({@link AppVersion}), which the layout shows only to a signed-in
 * caller, and the build's opaque identifier ({@link AppBuildId}) for the page's build meta tag, to
 * every layout model. Scoped to {@link UsesLayoutModel}.
 */
@ControllerAdvice(annotations = UsesLayoutModel.class)
public class AppVersionAdvice {

  /** The version, resolved once from the build info. */
  private final String version;

  /** The build's opaque identifier, derived once from the build info. */
  private final String buildId;

  /**
   * Resolves the version and the build identifier the advice exposes.
   *
   * @param buildProperties the build info; empty when the context has none
   */
  public AppVersionAdvice(@NotNull Optional<BuildProperties> buildProperties) {
    BuildProperties build = buildProperties.orElse(null);
    this.version = AppVersion.of(build);
    this.buildId = AppBuildId.of(build);
  }

  /**
   * Resolves the version string for the {@code appVersion} Thymeleaf model attribute.
   *
   * @return the version {@link AppVersion#of} resolves, never blank
   */
  @ModelAttribute("appVersion")
  public String appVersion() {
    return version;
  }

  /**
   * Resolves the build identifier for the {@code appBuildId} Thymeleaf model attribute.
   *
   * @return the identifier {@link AppBuildId#of} derives, never blank
   */
  @ModelAttribute("appBuildId")
  public String appBuildId() {
    return buildId;
  }
}
