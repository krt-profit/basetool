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

package de.greluc.krt.profit.basetool.testsupport.profile;

import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * Reads the shipped {@code prod} profile, {@code application-prod.yml} on the test classpath, as
 * flat properties, so a test can run a component with exactly the settings production binds.
 * Placeholders stay unresolved and YAML aliases are expanded.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProductionProfile {

  /**
   * Returns every property of the {@code prod} profile whose name starts with the prefix.
   *
   * @param prefix the name prefix, such as {@code spring.ssl.bundle.jks.redis-trust.}
   * @return the matching properties by their full names
   * @throws IllegalStateException if the profile holds no property with that prefix
   */
  public static @NotNull @Unmodifiable Map<String, String> properties(@NotNull String prefix) {
    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application-prod.yml"));
    Properties all = yaml.getObject();
    Map<String, String> matching = new HashMap<>();
    if (all != null) {
      all.stringPropertyNames().stream()
          .filter(name -> name.startsWith(prefix))
          .forEach(name -> matching.put(name, all.getProperty(name)));
    }
    if (matching.isEmpty()) {
      throw new IllegalStateException("the prod profile has no property under " + prefix);
    }
    return Map.copyOf(matching);
  }
}
