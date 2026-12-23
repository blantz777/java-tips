/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package net.blantz.javatips;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Not a test: asks the cluster's real write model for topics and prints them, to see what it
 * proposes. It runs only when asked to, and needs the router's gateway.
 *
 * <pre>
 * JAVA_TIPS_PROPOSE=1 ./gradlew test --rerun --tests '*ProposeLiveTest' --info
 * </pre>
 *
 * The proposals are written to {@code build/live/proposals.json}.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "JAVA_TIPS_PROPOSE", matches = ".+")
class ProposeLiveTest {

  @TempDir static Path data;

  @DynamicPropertySource
  static void dataDir(final DynamicPropertyRegistry registry) {
    registry.add("java-tips.data-dir", data::toString);
  }

  @Autowired private Proposer proposer;

  @Test
  void proposeTopics() throws Exception {
    final var added = proposer.propose();
    added.forEach(p -> System.out.println("[java-tips] " + p.topic()));
    assertThat(added).isNotEmpty();
    Files.copy(
        data.resolve("proposals.json"),
        Files.createDirectories(Path.of("build/live")).resolve("proposals.json"),
        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
  }
}
