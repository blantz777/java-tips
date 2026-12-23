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

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.blantz.cloudchat.CloudHttp;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts that need the settings: the models, the clock, the workers. */
@Configuration
public class TipsConfig {

  /** The models, asked through the router's gateway; the writer and the proposer share it. */
  @Bean
  OllamaChat tipChat(final JavaTipsProperties props) {
    return new OllamaChat(
        props.gatewayUrl(),
        Map.of(
            props.writeModel(), new OllamaChat.Model(props.writeNumCtx(), props.writeThink()),
            props.checkModel(), new OllamaChat.Model(props.checkNumCtx(), props.checkThink())),
        Duration.ofSeconds(props.chatTimeoutSeconds()),
        new CloudHttp(new ObjectMapper()));
  }

  @Bean
  TipWriter tipWriter(final JavaTipsProperties props, final CodeCheck code, final OllamaChat chat) {
    return new TipWriter(chat, props.writeModel(), props.checkModel(), code);
  }

  @Bean
  Clock clock() {
    return Clock.system(ZoneId.systemDefault());
  }

  /** One at a time: a tip takes a model's minutes, and the node has one slot per big model. */
  @Bean(destroyMethod = "close")
  ExecutorService tipWorkers() {
    return Executors.newSingleThreadExecutor();
  }
}
