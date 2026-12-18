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
package com.lantz.javatips;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Makes the day's suggestion each morning, so it is waiting when the user looks. */
@Component
public class Daily {

  private static final Logger LOG = LoggerFactory.getLogger(Daily.class);

  private final TipService service;

  public Daily(final TipService service) {
    this.service = service;
  }

  @Scheduled(cron = "${java-tips.suggest-cron:0 0 6 * * *}")
  void suggest() {
    LOG.info(
        "today's tip: {}",
        service
            .today()
            .map(t -> t.title() + " (" + t.status() + ")")
            .orElse("the pool is used up"));
  }
}
