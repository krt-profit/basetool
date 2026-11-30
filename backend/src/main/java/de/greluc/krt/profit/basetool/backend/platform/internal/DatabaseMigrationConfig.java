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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrations;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Brings the schema up to date, or checks that it is, before the {@code entityManagerFactory} bean
 * initializes, so Hibernate's schema validation sees the release's schema (REQ-DATA-051).
 *
 * <p>Honours {@code spring.flyway.enabled=false}; {@link DatabaseMigrationProperties} chooses
 * between migrating, the default, and validating only.
 */
@Configuration
public class DatabaseMigrationConfig {

  /**
   * Registers a {@link BeanPostProcessor} that applies the configured {@link DatabaseMigrationMode}
   * to the application's data source just before the {@code entityManagerFactory} bean is
   * initialized.
   *
   * @param dataSourceProvider lazy provider, resolved only when the processor fires
   * @param propertiesProvider lazy provider of the bound migration mode, resolved likewise, so the
   *     binding post-processor has bound and validated it
   * @param env environment used to skip migration when {@code spring.flyway.enabled=false}
   * @return the registered post-processor
   */
  @NotNull
  @Bean
  public static BeanPostProcessor flywayMigrationBeanPostProcessor(
      ObjectProvider<DataSource> dataSourceProvider,
      ObjectProvider<DatabaseMigrationProperties> propertiesProvider,
      Environment env) {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessBeforeInitialization(Object bean, String beanName)
          throws BeansException {
        if ("entityManagerFactory".equals(beanName)
            && "true".equalsIgnoreCase(env.getProperty("spring.flyway.enabled", "true"))) {
          propertiesProvider
              .getObject()
              .migrationMode()
              .apply(
                  DatabaseMigrations.configure().dataSource(dataSourceProvider.getObject()).load());
        }
        return bean;
      }
    };
  }
}
