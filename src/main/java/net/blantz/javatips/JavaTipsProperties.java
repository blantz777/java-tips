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

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The app's settings.
 *
 * @param dataDir where the tips are kept
 * @param gatewayUrl the router's gateway to the node whose models write and check the tips
 * @param writeModel the model that writes a tip
 * @param writeNumCtx its context window, as every client of that model sends it
 * @param writeThink how much it thinks first ({@link OllamaChat.Model})
 * @param checkModel the model that reads the tip against Java as a check
 * @param checkNumCtx its context window
 * @param checkThink how much it thinks first
 * @param chatTimeoutSeconds how long one answer of a model may take
 */
@ConfigurationProperties(prefix = "java-tips")
public record JavaTipsProperties(
    @DefaultValue("data") String dataDir,
    @DefaultValue("http://localhost:8080/ollama/ultra128") String gatewayUrl,
    @DefaultValue("gpt-oss:120b") String writeModel,
    @DefaultValue("32768") int writeNumCtx,
    @DefaultValue("low") String writeThink,
    @DefaultValue("qwen3.5:4b") String checkModel,
    @DefaultValue("16384") int checkNumCtx,
    @DefaultValue("false") String checkThink,
    @DefaultValue("300") long chatTimeoutSeconds) {}
