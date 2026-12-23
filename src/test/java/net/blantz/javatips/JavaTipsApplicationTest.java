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

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// The cluster file and the secrets are given here, not by @DynamicPropertySource: the imports of
// application.properties are resolved before a dynamic property exists, and the test must not read
// this machine's cluster file or secrets.
@SpringBootTest(
    properties = {
      "cluster.config=/nonexistent/cluster.properties",
      "cluster.secrets=/nonexistent/ai-secrets/"
    })
class JavaTipsApplicationTest {

  @TempDir static Path dir;

  @DynamicPropertySource
  static void data(final DynamicPropertyRegistry registry) {
    registry.add("java-tips.data-dir", dir::toString);
  }

  @Autowired private JavaTipsProperties props;
  @Autowired private TipsController controller;
  @Autowired private TipWriter writer;
  @Autowired private WebApplicationContext context;

  @Test
  void startsOnTheDefaultsWithTheModelsOfTheCluster() {
    assertThat(props.gatewayUrl()).isEqualTo("http://localhost:8080/ollama/ultra128");
    assertThat(props.writeModel()).isEqualTo("gpt-oss:120b");
    assertThat(props.writeNumCtx()).isEqualTo(32_768);
    assertThat(props.writeThink()).isEqualTo("low");
    assertThat(props.checkModel()).isEqualTo("qwen3.5:4b");
    assertThat(props.checkNumCtx()).isEqualTo(16_384);
    assertThat(props.checkThink()).isEqualTo("false");
    assertThat(props.chatTimeoutSeconds()).isEqualTo(300);
    assertThat(controller).isNotNull();
    assertThat(writer).isNotNull();
  }

  @Test
  void theFilesOfThePageAreNeverKeptByABrowser() throws Exception {
    for (final String file : new String[] {"/index.html", "/app.js", "/app.css"}) {
      MockMvcBuilders.webAppContextSetup(context)
          .build()
          .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(file))
          .andExpect(
              org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                  .string("Cache-Control", "no-store"));
    }
  }
}
