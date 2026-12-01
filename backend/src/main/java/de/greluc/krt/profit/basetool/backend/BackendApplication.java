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
import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Spring Boot entry point for the backend module.
 *
 * <p>Enables scheduling for the periodic tasks and registers every {@code @ConfigurationProperties}
 * record in the backend packages by scanning.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class BackendApplication {

  /**
   * Standard Spring Boot main; delegates to {@link SpringApplication#run(Class, String...)} with
   * this class as the primary source.
   *
   * <p>With the first argument {@value DatabaseMigrationCommand#ARGUMENT} it runs the one-shot
   * migration step instead and exits with its code (REQ-DATA-051).
   *
   * @param args command-line arguments forwarded to Spring Boot
   */
  public static void main(String[] args) {
    if (DatabaseMigrationCommand.isRequested(args)) {
      System.exit(DatabaseMigrationCommand.run(Arrays.copyOfRange(args, 1, args.length)));
    } else {
      SpringApplication.run(BackendApplication.class, args);
    }
  }
}
