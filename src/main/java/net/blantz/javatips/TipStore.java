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
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Every tip there has been, kept in one JSON file ({@code tips.json} in the data directory), whole
 * or not at all. The vetoes in it are what keeps a topic from coming back.
 */
@Service
public class TipStore {

  private static final ObjectMapper MAPPER =
      new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

  private final Path file;
  private final List<Tip> tips = new ArrayList<>();

  @Autowired
  public TipStore(final JavaTipsProperties props) {
    this(Path.of(props.dataDir()));
  }

  TipStore(final Path dir) {
    this.file = dir.resolve("tips.json");
    try {
      Files.createDirectories(dir);
      if (Files.exists(file)) {
        tips.addAll(MAPPER.readValue(file.toFile(), new TypeReference<List<Tip>>() {}));
      }
    } catch (final IOException e) {
      throw new UncheckedIOException("the tips can't be read: " + file, e);
    }
  }

  /** Every tip, oldest first. */
  public List<Tip> all() {
    synchronized (this) {
      return List.copyOf(tips);
    }
  }

  /** The tip with this id. */
  public Optional<Tip> find(final String id) {
    synchronized (this) {
      return tips.stream().filter(t -> t.id().equals(id)).findFirst();
    }
  }

  /** Adds a tip, or replaces the one with its id, and keeps the file in step. */
  public Tip save(final Tip tip) {
    synchronized (this) {
      final int at = tips.indexOf(find(tip.id()).orElse(null));
      if (at < 0) {
        tips.add(tip);
      } else {
        tips.set(at, tip);
      }
      write();
      return tip;
    }
  }

  private void write() {
    final Path beside = file.resolveSibling(file.getFileName() + ".tmp");
    try {
      Files.writeString(beside, MAPPER.writeValueAsString(tips) + "\n", StandardCharsets.UTF_8);
      Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (final IOException e) {
      throw new UncheckedIOException("the tips can't be saved: " + file, e);
    }
  }
}
