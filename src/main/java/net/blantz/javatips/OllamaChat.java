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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.util.Map;
import net.blantz.cloudchat.CloudChatProvider;
import net.blantz.cloudchat.CloudChatRequest;
import net.blantz.cloudchat.CloudChatResponse;
import net.blantz.cloudchat.CloudHttp;

/**
 * Asks a model of the cluster directly, through the router's gateway to a node's Ollama ({@code
 * /ollama/<node>/api/chat}): the model alone, in the node's line behind the chats. The router's
 * chat routes are not used for this, since they add what they find in the documents and may answer
 * with a tool or a picture.
 */
public class OllamaChat implements CloudChatProvider {

  private static final String NAME = "ollama";

  /** The router lets chats go first. */
  private static final Map<String, String> HEADERS = Map.of("X-Cluster-Priority", "background");

  /**
   * How one model is asked.
   *
   * @param numCtx its context window, which must be the one every other client of that model sends,
   *     or Ollama loads the model anew
   * @param think how much it thinks before it answers: "true", "false", a level the model knows
   *     ("low"), or blank for the model's own default
   */
  public record Model(int numCtx, String think) {}

  private final String gatewayUrl;
  private final Map<String, Model> models;
  private final Duration timeout;
  private final CloudHttp http;

  /**
   * @param gatewayUrl the router's gateway to the node ({@code .../ollama/ultra128})
   * @param models how each model is asked, by its name; a model not listed gets its defaults
   * @param timeout how long one answer may take
   * @param http sends the request
   */
  public OllamaChat(
      final String gatewayUrl,
      final Map<String, Model> models,
      final Duration timeout,
      final CloudHttp http) {
    this.gatewayUrl = gatewayUrl;
    this.models = Map.copyOf(models);
    this.timeout = timeout;
    this.http = http;
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public CloudChatResponse send(final CloudChatRequest request) {
    final ObjectNode body = http.mapper().createObjectNode();
    body.put("model", request.model()).put("stream", false);
    final ArrayNode messages = body.putArray("messages");
    if (request.system() != null) {
      messages.addObject().put("role", "system").put("content", request.system());
    }
    messages.addObject().put("role", "user").put("content", request.userPrompt());
    final ObjectNode options = body.putObject("options");
    final Model model = models.get(request.model());
    if (model != null) {
      options.put("num_ctx", model.numCtx());
      final String think = model.think().strip();
      if ("true".equals(think) || "false".equals(think)) {
        body.put("think", Boolean.parseBoolean(think));
      } else if (!think.isEmpty()) {
        body.put("think", think);
      }
    }
    if (request.temperature() != null) options.put("temperature", request.temperature());
    if (request.maxTokens() != null) options.put("num_predict", request.maxTokens());
    final JsonNode reply = http.postJson(NAME, gatewayUrl + "/api/chat", HEADERS, body, timeout);
    return new CloudChatResponse(
        reply.path("message").path("content").asText().strip(),
        reply.path("done_reason").asText("stop"));
  }
}
