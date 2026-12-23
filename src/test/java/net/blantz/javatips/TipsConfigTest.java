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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.Test;

class TipsConfigTest {

  private final TipsConfig config = new TipsConfig();

  private final JavaTipsProperties props =
      new JavaTipsProperties(
          "data",
          "http://localhost:1/ollama/node",
          "writer",
          1000,
          "low",
          "checker",
          500,
          "false",
          7);

  @Test
  void theChatIsTheOllamaGatewayClient() {
    assertThat(config.tipChat(props)).isNotNull().extracting(OllamaChat::name).isEqualTo("ollama");
  }

  @Test
  void theWriterIsBuiltFromTheChatAndTheCodeCheck() {
    assertThat(config.tipWriter(props, new CodeCheck(), config.tipChat(props))).isNotNull();
  }

  @Test
  void theClockTellsTheTimeOfThisMachinesZone() {
    final Clock clock = config.clock();
    assertThat(clock.getZone()).isEqualTo(ZoneId.systemDefault());
    assertThat(Duration.between(clock.instant(), Instant.now()).abs())
        .isLessThan(Duration.ofMinutes(1));
  }

  @Test
  void theWorkersAreOneThreadThatRunsWhatItIsGiven() throws Exception {
    final ExecutorService workers = config.tipWorkers();
    try {
      assertThat(workers.submit(() -> "done").get()).isEqualTo("done");
    } finally {
      workers.close();
    }
  }
}
