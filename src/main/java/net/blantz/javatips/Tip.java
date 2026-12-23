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

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One tip on its way: suggested, vetoed or accepted, written, drawn and posted.
 *
 * @param id its address
 * @param topicId the topic of the pool it is about
 * @param title the headline of the suggestion
 * @param point the point of the suggestion in a sentence
 * @param day the day it was suggested (ISO date)
 * @param status where it is
 * @param reason why the user vetoed it, if they said
 * @param posterVetoes why the user vetoed a poster of it, each time
 * @param content what the poster says, once written
 * @param problem what went wrong or what could not be checked, if anything
 */
public record Tip(
    String id,
    String topicId,
    String title,
    String point,
    String day,
    Status status,
    @Nullable String reason,
    List<String> posterVetoes,
    @Nullable Content content,
    @Nullable String problem) {

  public Tip {
    posterVetoes = List.copyOf(posterVetoes);
  }

  /** A new suggestion. */
  static Tip suggested(final String id, final Topic topic, final String day) {
    return new Tip(
        id,
        topic.id(),
        topic.title(),
        topic.point(),
        day,
        Status.SUGGESTED,
        null,
        List.of(),
        null,
        null);
  }

  Tip with(final Status newStatus) {
    return new Tip(
        id, topicId, title, point, day, newStatus, reason, posterVetoes, content, problem);
  }

  Tip withReason(final Status newStatus, final @Nullable String why) {
    return new Tip(id, topicId, title, point, day, newStatus, why, posterVetoes, content, problem);
  }

  Tip withContent(
      final Status newStatus, final @Nullable Content written, final @Nullable String note) {
    return new Tip(id, topicId, title, point, day, newStatus, reason, posterVetoes, written, note);
  }

  Tip withPosterVeto(final String why) {
    final List<String> all = new ArrayList<>(posterVetoes);
    all.add(why);
    return new Tip(id, topicId, title, point, day, status, reason, all, content, problem);
  }
}
