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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.blantz.appcommons.testing.TestNet;
import net.blantz.cloudchat.CloudChatException;
import net.blantz.cloudchat.CloudChatRequest;
import net.blantz.cloudchat.CloudChatResponse;
import net.blantz.cloudchat.CloudHttp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OllamaChatTest {

  private static final String CHAT = "/ollama/node/api/chat";

  private WireMockServer server;
  private OllamaChat chat;

  @BeforeEach
  void setUp() {
    server = new WireMockServer(options().bindAddress(TestNet.LOOPBACK).dynamicPort());
    server.start();
    chat =
        new OllamaChat(
            "http://" + TestNet.LOOPBACK + ":" + server.port() + "/ollama/node",
            Map.of(
                "big", new OllamaChat.Model(32_768, " low "),
                "small", new OllamaChat.Model(16_384, "false"),
                "eager", new OllamaChat.Model(8_192, "true"),
                "plain", new OllamaChat.Model(4_096, " ")),
            Duration.ofSeconds(2),
            new CloudHttp(new ObjectMapper()));
  }

  @AfterEach
  void tearDown() {
    server.stop();
  }

  @Test
  void asksTheModelAloneBehindTheChatsWithItsContextWindow() {
    server.stubFor(
        post(CHAT)
            .willReturn(
                okJson(
                    "{\"message\":{\"role\":\"assistant\",\"thinking\":\"hm\","
                        + "\"content\":\" {\\\"ok\\\": true}\\n\"},\"done_reason\":\"length\"}")));

    final CloudChatResponse reply =
        chat.send(
            CloudChatRequest.of("big", "Be brief.", List.of(), "Why?")
                .withMaxTokens(400)
                .withTemperature(0.4));

    assertThat(reply.text()).isEqualTo("{\"ok\": true}");
    assertThat(reply.stopReason()).isEqualTo("length");
    assertThat(chat.name()).isEqualTo("ollama");
    server.verify(
        postRequestedFor(urlEqualTo(CHAT))
            .withHeader("X-Cluster-Priority", equalTo("background"))
            .withRequestBody(
                equalToJson(
                    "{\"model\":\"big\",\"stream\":false,\"think\":\"low\",\"messages\":["
                        + "{\"role\":\"system\",\"content\":\"Be brief.\"},"
                        + "{\"role\":\"user\",\"content\":\"Why?\"}],"
                        + "\"options\":{\"num_ctx\":32768,\"temperature\":0.4,\"num_predict\":400}}")));
  }

  @Test
  void whatIsNotGivenIsNotSent() {
    server.stubFor(post(CHAT).willReturn(okJson("{\"message\":{\"content\":\"Because.\"}}")));

    final CloudChatResponse reply =
        chat.send(CloudChatRequest.of("other", null, List.of(), "Why?"));

    assertThat(reply.text()).isEqualTo("Because.");
    assertThat(reply.stopReason()).isEqualTo("stop");
    server.verify(
        postRequestedFor(urlEqualTo(CHAT))
            .withRequestBody(
                equalToJson(
                    "{\"model\":\"other\",\"stream\":false,\"messages\":["
                        + "{\"role\":\"user\",\"content\":\"Why?\"}],\"options\":{}}")));
  }

  @Test
  void aModelThinksAsMuchAsItsSettingSays() {
    server.stubFor(post(CHAT).willReturn(okJson("{\"message\":{\"content\":\"x\"}}")));
    chat.send(CloudChatRequest.of("small", null, List.of(), "a"));
    chat.send(CloudChatRequest.of("eager", null, List.of(), "b"));
    chat.send(CloudChatRequest.of("plain", null, List.of(), "c"));

    server.verify(
        postRequestedFor(urlEqualTo(CHAT))
            .withRequestBody(
                equalToJson(
                    "{\"model\":\"small\",\"stream\":false,\"think\":false,\"messages\":["
                        + "{\"role\":\"user\",\"content\":\"a\"}],\"options\":{\"num_ctx\":16384}}")));
    server.verify(
        postRequestedFor(urlEqualTo(CHAT))
            .withRequestBody(
                equalToJson(
                    "{\"model\":\"eager\",\"stream\":false,\"think\":true,\"messages\":["
                        + "{\"role\":\"user\",\"content\":\"b\"}],\"options\":{\"num_ctx\":8192}}")));
    server.verify(
        postRequestedFor(urlEqualTo(CHAT))
            .withRequestBody(
                equalToJson(
                    "{\"model\":\"plain\",\"stream\":false,\"messages\":["
                        + "{\"role\":\"user\",\"content\":\"c\"}],\"options\":{\"num_ctx\":4096}}")));
  }

  @Test
  void anAnswerWithoutAMessageIsEmptyAndARefusalIsAnError() {
    server.stubFor(post(CHAT).willReturn(okJson("{}")));
    assertThat(chat.send(CloudChatRequest.of("big", null, List.of(), "Why?")).text()).isEmpty();

    server.stubFor(post(CHAT).willReturn(aResponse().withStatus(503)));
    assertThatThrownBy(() -> chat.send(CloudChatRequest.of("big", null, List.of(), "Why?")))
        .isInstanceOf(CloudChatException.class)
        .hasMessage("ollama error (HTTP 503)");
  }
}
