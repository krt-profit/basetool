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

package de.greluc.krt.profit.basetool.backend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.BackendApplication;
import de.greluc.krt.profit.basetool.testsupport.process.OwnedProcessTree;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * No bean needs a live service while the context refreshes (ADR-0209). The backend starts in a JVM
 * of its own with the settings the image's AOT training run gives it, read from the Dockerfile, so
 * a bean that opens a transaction in its constructor fails here and not first in the image build.
 */
class ContextRefreshWithoutServicesTest {

  private static final Path DOCKERFILE =
      TestTlsMaterial.repositoryRoot().resolve("docker/app/Dockerfile");

  /** The options of every module: they stand between the object layout and the module's own. */
  private static final Pattern SHARED_OPTIONS =
      Pattern.compile("\"\\$layout\" \\\\\\s+((?:-D\\S+ )+)\"\\$@\"");

  private static final Pattern BACKEND_OPTIONS =
      Pattern.compile("backend\\) set --(.*?);;", Pattern.DOTALL);

  private static final Pattern STUB_HOST = Pattern.compile("stub=\"([^\"]+)\"");
  private static final Pattern OPTION = Pattern.compile("-D[\\w.-]+=(?:\"[^\"]*\"|\\S*)");

  /** What a JVM needs of the environment; the rest could configure the application. */
  private static final Set<String> KEPT_ENVIRONMENT =
      Set.of("PATH", "SYSTEMROOT", "TEMP", "TMP", "HOME", "USERPROFILE");

  private static final Duration TIMEOUT = Duration.ofMinutes(3);
  private static final Duration STOP_BUDGET = Duration.ofSeconds(20);
  private static final int LOG_TAIL = 60;

  @TempDir private Path directory;

  @Test
  @DisplayName("the context refreshes without a database, as in the image's training run")
  void theContextRefreshesWithoutServices() throws Exception {
    Path log = directory.resolve("refresh.log");
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(trainingOptions());
    command.add("@" + classPathFile());
    command.add(BackendApplication.class.getName());
    ProcessBuilder refresh =
        new ProcessBuilder(command)
            .directory(directory.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile());
    refresh
        .environment()
        .keySet()
        .removeIf(name -> KEPT_ENVIRONMENT.stream().noneMatch(name::equalsIgnoreCase));

    int exit = OwnedProcessTree.run(refresh, TIMEOUT, STOP_BUDGET);

    assertThat(exit).as(() -> "the refresh needs a live service:\n" + tail(log)).isZero();
  }

  /** Reads the options of the backend's training run, with the stub host put in. */
  private static @NotNull List<String> trainingOptions() throws IOException {
    String dockerfile = Files.readString(DOCKERFILE, StandardCharsets.UTF_8);
    String stub = first(STUB_HOST, dockerfile);
    List<String> options =
        OPTION
            .matcher(first(SHARED_OPTIONS, dockerfile) + first(BACKEND_OPTIONS, dockerfile))
            .results()
            .map(MatchResult::group)
            .map(option -> option.replace("\"", "").replace("${stub}", stub))
            .toList();
    assertThat(options)
        .contains("-Dspring.context.exit=onRefresh")
        .anyMatch(option -> option.startsWith("-Dspring.datasource.url=") && option.contains(stub));
    return options;
  }

  private static @NotNull String first(@NotNull Pattern pattern, @NotNull String dockerfile) {
    Matcher matcher = pattern.matcher(dockerfile);
    assertThat(matcher.find()).as("%s in %s", pattern, DOCKERFILE).isTrue();
    return matcher.group(1);
  }

  /** Writes the class path without the test classes to an argument file, as it is too long. */
  private @NotNull Path classPathFile() throws IOException {
    String classPath =
        Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator, -1))
            .filter(entry -> !Path.of(entry).endsWith(Path.of("classes", "java", "test")))
            .filter(entry -> !Path.of(entry).endsWith(Path.of("resources", "test")))
            .collect(Collectors.joining(File.pathSeparator));
    return Files.writeString(
        directory.resolve("classpath.args"), "-cp \"" + classPath.replace("\\", "\\\\") + "\"");
  }

  private static @NotNull String tail(@NotNull Path log) {
    try {
      List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
      return String.join("\n", lines.subList(Math.max(0, lines.size() - LOG_TAIL), lines.size()));
    } catch (IOException unreadable) {
      return "no log: " + unreadable;
    }
  }
}
