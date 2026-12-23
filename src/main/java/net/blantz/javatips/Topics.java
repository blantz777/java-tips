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
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/** The curated pool of tips, read once from {@code topics.json}. */
@Service
public class Topics {

  private final List<Topic> all;
  private final @Nullable Proposals proposals;

  @Autowired
  public Topics(final Proposals proposals) {
    this("topics.json", proposals);
  }

  /** The pool that comes with the app, and no proposals. */
  Topics() {
    this("topics.json", null);
  }

  Topics(final String resource) {
    this(resource, null);
  }

  Topics(final String resource, final @Nullable Proposals proposals) {
    this.proposals = proposals;
    try (InputStream in = new ClassPathResource(resource).getInputStream()) {
      all = List.copyOf(new ObjectMapper().readValue(in, new TypeReference<List<Topic>>() {}));
    } catch (final IOException e) {
      throw new UncheckedIOException("the topic pool can't be read: " + resource, e);
    }
  }

  /** Every topic, in the file's order, then the proposed topics you accepted. */
  public List<Topic> all() {
    final Proposals accepted = proposals;
    if (accepted == null) return all;
    return Stream.concat(all.stream(), accepted.accepted().stream()).toList();
  }

  /** The topic with this id. */
  public Optional<Topic> find(final String id) {
    return all().stream().filter(t -> t.id().equals(id)).findFirst();
  }
}
