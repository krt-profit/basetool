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

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.util.Credentials;
import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrations;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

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
   * to the application's database just before the {@code entityManagerFactory} bean is initialized,
   * over connections outside the serving pool.
   *
   * @param poolProvider lazy provider of the serving pool, resolved only when the processor fires
   * @param propertiesProvider lazy provider of the bound migration mode, resolved likewise, so the
   *     binding post-processor has bound and validated it
   * @param env environment used to skip migration when {@code spring.flyway.enabled=false}
   * @return the registered post-processor
   */
  @NotNull
  @Bean
  public static BeanPostProcessor flywayMigrationBeanPostProcessor(
      ObjectProvider<HikariDataSource> poolProvider,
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
                  DatabaseMigrations.configure()
                      .dataSource(ownConnections(poolProvider.getObject()))
                      .load());
        }
        return bean;
      }
    };
  }

  /**
   * Opens connections as the serving pool does, but outside it, so a migration waits for a lock
   * without the pool's {@code lock_timeout} (REQ-DATA-009).
   *
   * @param pool the serving pool, whose URL, login and driver properties apply
   * @return a data source that opens a connection on each call and pools none
   */
  static @NotNull DataSource ownConnections(@NotNull HikariDataSource pool) {
    Credentials login = pool.getCredentials();
    DriverManagerDataSource connections =
        new DriverManagerDataSource(pool.getJdbcUrl(), login.getUsername(), login.getPassword());
    connections.setConnectionProperties(pool.getDataSourceProperties());
    return connections;
  }
}
