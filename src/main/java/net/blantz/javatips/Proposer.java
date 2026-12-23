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
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import net.blantz.cloudchat.CloudChatProvider;
import net.blantz.cloudchat.CloudChatRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Has the write model propose new topics, which wait on the page until you answer them. */
@Service
public class Proposer {

  /** How many topics one request asks for. */
  static final int ASK = 6;

  /** No more proposals are asked for while this many wait for an answer. */
  static final int MAX_PENDING = 8;

  static final int MAX_TITLE = 60;
  static final int MAX_POINT = 130;

  private static final Pattern AREA = Pattern.compile("core|spring|java[0-9]{1,2}");
  private static final Set<String> TEMPLATES =
      Set.of(
          Content.BEFORE_AFTER,
          Content.EXPLAINER,
          Content.CODE_OUTPUT,
          Content.FLOW,
          Content.HIERARCHY);
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final String SYSTEM =
      """
      You choose topics for a daily Java tip that becomes one picture for LinkedIn. You answer \
      with a JSON array and nothing else.""";

  private final CloudChatProvider chat;
  private final String model;
  private final Topics topics;
  private final Proposals proposals;
  private final Clock clock;

  @Autowired
  public Proposer(
      final CloudChatProvider chat,
      final JavaTipsProperties props,
      final Topics topics,
      final Proposals proposals,
      final Clock clock) {
    this(chat, props.writeModel(), topics, proposals, clock);
  }

  Proposer(
      final CloudChatProvider chat,
      final String model,
      final Topics topics,
      final Proposals proposals,
      final Clock clock) {
    this.chat = chat;
    this.model = model;
    this.topics = topics;
    this.proposals = proposals;
    this.clock = clock;
  }

  /**
   * Asks the model for new topics and keeps the usable ones as proposals.
   *
   * @return the proposals just added
   * @throws IllegalStateException when enough proposals wait already, or none of the answer was
   *     usable
   */
  public List<Proposals.Proposal> propose() {
    final List<Proposals.Proposal> waiting = proposals.pending();
    if (waiting.size() >= MAX_PENDING) {
      throw new IllegalStateException(
          waiting.size() + " proposed topics wait for your answer already");
    }
    final String reply =
        chat.send(
                CloudChatRequest.of(model, SYSTEM, List.of(), prompt())
                    .withMaxTokens(3000)
                    .withTemperature(0.8))
            .text();
    final List<Proposals.Proposal> added = usable(reply);
    if (added.isEmpty()) throw new IllegalStateException("the answer had no usable topic");
    proposals.add(added);
    return added;
  }

  private String prompt() {
    final List<String> known = new ArrayList<>(topics.all().stream().map(Topic::title).toList());
    proposals.all().stream()
        .filter(p -> p.state() != Proposals.State.ACCEPTED)
        .forEach(p -> known.add(p.topic().title()));
    return """
        Propose %d new topics for a Java tip. Each is one thing a working Java programmer can \
        learn from a single picture: a pitfall, a feature, a small idea. Mix the levels and the \
        areas, and prefer what most programmers still get wrong or have not heard of.

        Answer with a JSON array of %d objects, each with:
        "title": at most %d characters, the tip's headline topic;
        "point": one sentence ending in a full stop, at most %d characters, saying what the tip \
        teaches;
        "area": "core", "spring", or "javaN" for a feature that came in Java N (such as "java21");
        "level": 1 (basic), 2 (everyday) or 3 (advanced);
        "template": one of "before-after" (a mistake and its fix), "explainer" (an example and \
        how it works), "code-output" (code and what it prints, with no hash codes, times or \
        random numbers), "flow" (3 to 5 steps in a row), "hierarchy" (a tree of types).

        Do not repeat or rephrase any of these topics, which exist already or were turned down:
        %s
        """
        .formatted(ASK, ASK, MAX_TITLE, MAX_POINT, String.join("; ", known));
  }

  private List<Proposals.Proposal> usable(final String reply) {
    final int from = reply.indexOf('[');
    final int to = reply.lastIndexOf(']');
    if (from < 0 || to < from) throw new IllegalStateException("the answer was not a JSON array");
    final JsonNode array;
    try {
      array = MAPPER.readTree(reply.substring(from, to + 1));
    } catch (final com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException("the answer was not a JSON array", e);
    }
    final Set<String> ids = new HashSet<>();
    final Set<String> titles = new HashSet<>();
    topics.all().forEach(t -> remember(t, ids, titles));
    proposals.all().forEach(p -> remember(p.topic(), ids, titles));
    final String today = LocalDate.now(clock).toString();
    final List<Proposals.Proposal> added = new ArrayList<>();
    for (final JsonNode node : array) {
      final Optional<Topic> found = topic(node);
      if (found.isEmpty()) continue;
      final Topic topic = found.get();
      if (ids.contains(topic.id()) || titles.contains(normal(topic.title()))) continue;
      remember(topic, ids, titles);
      added.add(new Proposals.Proposal(topic, Proposals.State.PROPOSED, today));
    }
    return added;
  }

  private static void remember(final Topic topic, final Set<String> ids, final Set<String> titles) {
    ids.add(topic.id());
    titles.add(normal(topic.title()));
  }

  private static Optional<Topic> topic(final JsonNode node) {
    final String title = node.path("title").asText("").strip();
    final String point = node.path("point").asText("").strip();
    final String area = node.path("area").asText("").strip();
    final String template = node.path("template").asText("").strip();
    final int level = node.path("level").asInt(0);
    final String id = slug(title);
    final boolean fine =
        !id.isEmpty()
            && title.length() <= MAX_TITLE
            && point.length() <= MAX_POINT
            && point.endsWith(".")
            && AREA.matcher(area).matches()
            && level >= 1
            && level <= Suggester.MAX_LEVEL
            && TEMPLATES.contains(template);
    return fine
        ? Optional.of(new Topic(id, title, point, area, level, template))
        : Optional.empty();
  }

  static String slug(final String title) {
    return title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
  }

  private static String normal(final String title) {
    return title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
  }
}
