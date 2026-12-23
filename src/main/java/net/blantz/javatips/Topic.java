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

import com.fasterxml.jackson.annotation.JsonCreator;
import org.jspecify.annotations.Nullable;

/**
 * A tip worth a developer's minute, from the curated pool.
 *
 * @param id its name, never repeated
 * @param title the headline the day's suggestion shows
 * @param point the point in a sentence
 * @param area where it belongs: core, a Java version (java21) or spring
 * @param level 1 for basic, 3 for advanced
 * @param template the kind of picture it would be ({@code before-after})
 * @param note facts the writer is given with the topic, for an API a model remembers wrongly (its
 *     real classes and methods); empty for most
 */
public record Topic(
    String id,
    String title,
    String point,
    String area,
    int level,
    String template,
    @Nullable String note) {

  /** A topic file's entry: one without a note has a null one here, read as empty. */
  @JsonCreator
  public Topic {}

  /** The note, never null. */
  @Override
  public String note() {
    return note == null ? "" : note;
  }

  /** A topic without a note. */
  public Topic(
      final String id,
      final String title,
      final String point,
      final String area,
      final int level,
      final String template) {
    this(id, title, point, area, level, template, "");
  }
}
