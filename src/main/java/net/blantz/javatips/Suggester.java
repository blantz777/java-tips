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

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Picks the day's tip from the pool: never a topic that was offered and vetoed or dropped, nor one
 * already made, and a run of "too basic" vetoes raises the level.
 */
@Service
public class Suggester {

  /** How many of the latest vetoes are read for their reasons. */
  static final int RECENT = 5;

  /** This many recent vetoes saying "basic" raise the level by one. */
  static final int BASIC_RAISES = 2;

  static final int MAX_LEVEL = 3;

  private final Topics topics;
  private final TipStore store;

  public Suggester(final Topics topics, final TipStore store) {
    this.topics = topics;
    this.store = store;
  }

  /**
   * The topic to suggest on a day.
   *
   * @return a topic, or empty when the pool is used up
   */
  public Optional<Topic> next(final LocalDate day) {
    final List<Tip> tips = store.all();
    final Set<String> used = tips.stream().map(Tip::topicId).collect(Collectors.toSet());
    final List<Topic> left = topics.all().stream().filter(t -> !used.contains(t.id())).toList();
    if (left.isEmpty()) return Optional.empty();
    final int wanted = (int) Math.min(MAX_LEVEL, 1 + basicVetoes(tips) / BASIC_RAISES);
    final List<Topic> fitting = left.stream().filter(t -> t.level() >= wanted).toList();
    final List<Topic> from = fitting.isEmpty() ? left : fitting;
    return Optional.of(
        from.get(new SplittableRandom(day.toEpochDay() + tips.size()).nextInt(from.size())));
  }

  private static long basicVetoes(final List<Tip> tips) {
    final List<Tip> vetoes = tips.stream().filter(Suggester::vetoed).toList();
    return vetoes.subList(Math.max(0, vetoes.size() - RECENT), vetoes.size()).stream()
        .filter(t -> t.reason() != null && t.reason().toLowerCase(Locale.ROOT).contains("basic"))
        .count();
  }

  private static boolean vetoed(final Tip tip) {
    return tip.status() == Status.VETOED || tip.status() == Status.DROPPED;
  }
}
