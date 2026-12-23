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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The topics a model has proposed, and what was answered to each, kept in {@code proposals.json}.
 */
@Service
public class Proposals {

  /** Where a proposal stands: waiting for an answer, or answered. */
  public enum State {
    PROPOSED,
    ACCEPTED,
    REJECTED
  }

  /** A proposed topic. */
  public record Proposal(Topic topic, State state, String proposedOn) {}

  private static final ObjectMapper MAPPER =
      new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

  private final Path file;
  private final List<Proposal> all = new ArrayList<>();

  @Autowired
  public Proposals(final JavaTipsProperties props) {
    this(Path.of(props.dataDir()));
  }

  Proposals(final Path dir) {
    this.file = dir.resolve("proposals.json");
    try {
      Files.createDirectories(dir);
      if (Files.exists(file)) {
        all.addAll(MAPPER.readValue(file.toFile(), new TypeReference<List<Proposal>>() {}));
      }
    } catch (final IOException e) {
      throw new UncheckedIOException("the proposals can't be read: " + file, e);
    }
  }

  /** Every proposal, oldest first. */
  public List<Proposal> all() {
    synchronized (this) {
      return List.copyOf(all);
    }
  }

  /** The proposals nobody has answered yet. */
  public List<Proposal> pending() {
    synchronized (this) {
      return all.stream().filter(p -> p.state() == State.PROPOSED).toList();
    }
  }

  /** The topics that were accepted, which join the pool. */
  public List<Topic> accepted() {
    synchronized (this) {
      return all.stream().filter(p -> p.state() == State.ACCEPTED).map(Proposal::topic).toList();
    }
  }

  /** Adds new proposals and keeps the file in step. */
  public void add(final List<Proposal> proposals) {
    synchronized (this) {
      all.addAll(proposals);
      write();
    }
  }

  /**
   * Answers a proposal.
   *
   * @throws NoSuchElementException when no proposal has this id
   * @throws IllegalStateException when it was answered already
   */
  public Proposal answer(final String id, final State state) {
    synchronized (this) {
      final int at =
          IntStream.range(0, all.size())
              .filter(i -> all.get(i).topic().id().equals(id))
              .findFirst()
              .orElseThrow(() -> new NoSuchElementException("no proposed topic " + id));
      final Proposal p = all.get(at);
      if (p.state() != State.PROPOSED) {
        throw new IllegalStateException("topic " + id + " was answered already");
      }
      final Proposal answered = new Proposal(p.topic(), state, p.proposedOn());
      all.set(at, answered);
      write();
      return answered;
    }
  }

  private void write() {
    final Path beside = file.resolveSibling(file.getFileName() + ".tmp");
    try {
      Files.writeString(beside, MAPPER.writeValueAsString(all) + "\n", StandardCharsets.UTF_8);
      Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (final IOException e) {
      throw new UncheckedIOException("the proposals can't be saved: " + file, e);
    }
  }
}
