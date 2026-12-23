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

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import net.blantz.appcommons.HomeNetwork;
import net.blantz.cloudchat.CloudChatException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page's API. Everything here is the user's alone: a request that did not come straight from
 * the home network is refused.
 */
@RestController
@RequestMapping("/api")
public class TipsController {

  /** How many tips the list shows. */
  static final int RECENT = 30;

  /** What a veto says. */
  public record Veto(@Nullable String reason, @Nullable Boolean redraw) {}

  private final TipService service;
  private final Poster poster;
  private final Proposer proposer;
  private final Proposals proposals;

  public TipsController(
      final TipService service,
      final Poster poster,
      final Proposer proposer,
      final Proposals proposals) {
    this.service = service;
    this.poster = poster;
    this.proposer = proposer;
    this.proposals = proposals;
  }

  /** The proposed topics that wait for an answer. */
  @GetMapping("/proposals")
  public List<Proposals.Proposal> proposals(final HttpServletRequest request) {
    home(request);
    return proposals.pending();
  }

  /** Asks the model for more topics; the answer is the ones it proposed. */
  @PostMapping("/proposals/ask")
  public List<Proposals.Proposal> ask(final HttpServletRequest request) {
    home(request);
    return proposer.propose();
  }

  @PostMapping("/proposals/{id}/accept")
  public Proposals.Proposal acceptTopic(
      @PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return proposals.answer(id, Proposals.State.ACCEPTED);
  }

  @PostMapping("/proposals/{id}/reject")
  public Proposals.Proposal rejectTopic(
      @PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return proposals.answer(id, Proposals.State.REJECTED);
  }

  /** Today's tip, or 204 when the pool is used up. */
  @GetMapping("/today")
  public ResponseEntity<Tip> today(final HttpServletRequest request) {
    home(request);
    return service.today().map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
  }

  /** The latest tips, newest first. */
  @GetMapping("/tips")
  public List<Tip> tips(final HttpServletRequest request) {
    home(request);
    return service.recent(RECENT);
  }

  @GetMapping("/tips/{id}")
  public Tip tip(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return service.get(id);
  }

  @PostMapping("/tips/{id}/accept")
  public Tip accept(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return service.accept(id);
  }

  @PostMapping("/tips/{id}/retry")
  public Tip retry(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return service.retry(id);
  }

  /** Vetoes a suggestion; the answer is the next one (204 when the pool is used up). */
  @PostMapping("/tips/{id}/veto")
  public ResponseEntity<Tip> veto(
      @PathVariable final String id,
      @RequestBody(required = false) final @Nullable Veto body,
      final HttpServletRequest request) {
    home(request);
    return service
        .veto(id, reason(body))
        .map(ResponseEntity::ok)
        .orElse(ResponseEntity.noContent().build());
  }

  /** Vetoes a poster: drawn again ({@code redraw}) or dropped for another tip. */
  @PostMapping("/tips/{id}/poster-veto")
  public ResponseEntity<Tip> vetoPoster(
      @PathVariable final String id,
      @RequestBody(required = false) final @Nullable Veto body,
      final HttpServletRequest request) {
    home(request);
    return service
        .vetoPoster(id, reason(body), body != null && Boolean.TRUE.equals(body.redraw()))
        .map(ResponseEntity::ok)
        .orElse(ResponseEntity.noContent().build());
  }

  @PostMapping("/tips/{id}/posted")
  public Tip posted(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return service.posted(id);
  }

  /** The poster as a PNG. */
  @GetMapping(value = "/tips/{id}/poster.png", produces = MediaType.IMAGE_PNG_VALUE)
  public byte[] picture(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return poster.png(drawn(id));
  }

  /** The text of the post, to paste beside the picture. */
  @GetMapping(value = "/tips/{id}/post.txt", produces = MediaType.TEXT_PLAIN_VALUE)
  public String post(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    return drawn(id).post();
  }

  /** A Java file that compiles and runs the poster's example and checks what it claims. */
  @GetMapping(value = "/tips/{id}/proof.java", produces = MediaType.TEXT_PLAIN_VALUE)
  public String proof(@PathVariable final String id, final HttpServletRequest request) {
    home(request);
    final Content content = drawn(id);
    if (content.proof().isEmpty()) {
      throw new NoSuchElementException("tip " + id + " has no proof program");
    }
    final String run =
        content.preview().isBlank()
            ? "java <this file>"
            : "java --enable-preview --source 27 <this file>";
    return "// Proof for the poster \""
        + content.headline()
        + "\".\n// It runs the poster's example and checks what the poster says about it.\n// Run it: "
        + run
        + "\n"
        + String.join("\n", content.proof())
        + "\n";
  }

  @ExceptionHandler(NoSuchElementException.class)
  ResponseEntity<Map<String, String>> missing(final NoSuchElementException e) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(IllegalStateException.class)
  ResponseEntity<Map<String, String>> wrongTime(final IllegalStateException e) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(CloudChatException.class)
  ResponseEntity<Map<String, String>> modelFailed(final CloudChatException e) {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
  }

  private Content drawn(final String id) {
    final Content content = service.get(id).content();
    if (content == null) throw new NoSuchElementException("tip " + id + " has no poster yet");
    return content;
  }

  private static String reason(final @Nullable Veto body) {
    return body == null || body.reason() == null ? "" : body.reason().strip();
  }

  private static void home(final HttpServletRequest request) {
    if (HomeNetwork.proxied(request)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the home network only");
    }
  }
}
