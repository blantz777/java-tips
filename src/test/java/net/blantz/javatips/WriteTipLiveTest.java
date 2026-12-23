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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Not a test: writes one tip's poster with the cluster's real models and saves it, to see what they
 * make. It runs only when asked to, and needs the router's gateway.
 *
 * <pre>
 * JAVA_TIPS_LIVE=transactional-self-invocation ./gradlew test --rerun --tests '*WriteTipLiveTest' --info
 * </pre>
 *
 * The picture and the post are written to {@code build/live/}.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "JAVA_TIPS_LIVE", matches = ".+")
class WriteTipLiveTest {

  @TempDir static Path data;

  @DynamicPropertySource
  static void dataDir(final DynamicPropertyRegistry registry) {
    registry.add("java-tips.data-dir", data::toString);
  }

  @Autowired private TipWriter writer;
  @Autowired private Poster poster;
  @Autowired private Topics topics;

  @Test
  void writeATip() throws Exception {
    final String id = System.getenv("JAVA_TIPS_LIVE");
    final Topic topic = topics.find(id).orElseThrow();
    final TipWriter.Written written = writer.write(topic, List.of());
    System.out.println("[java-tips] " + id + ": " + written);
    assertThat(written.content()).as(written.problem()).isNotNull();
    final Path out = Files.createDirectories(Path.of("build/live"));
    Files.write(out.resolve(id + ".png"), poster.png(written.content()));
    Files.writeString(out.resolve(id + ".txt"), written.content().post());
    Files.write(out.resolve(id + "-proof.java"), written.content().proof());
  }
}
