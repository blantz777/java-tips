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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TipsControllerTest {

  @TempDir Path dir;

  private TipWriterTest.Chat chat;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    final Proposals proposals = new Proposals(dir);
    final Topics topics = new Topics("test-topics.json", proposals);
    final TipStore store = new TipStore(dir);
    chat = new TipWriterTest.Chat();
    final TipService service =
        new TipService(
            store,
            new Suggester(topics, store),
            topics,
            new TipWriter(chat, "writer", "checker", new CodeCheck()),
            new DirectExecutorService(),
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    final Proposer proposer =
        new Proposer(
            chat,
            "writer",
            topics,
            proposals,
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new TipsController(service, new Poster(), proposer, proposals))
            .build();
  }

  private String todayId() throws Exception {
    final String body =
        mvc.perform(get("/api/today")).andReturn().getResponse().getContentAsString();
    return body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
  }

  @Test
  void todayIsASuggestionAndTheListShowsIt() throws Exception {
    mvc.perform(get("/api/today"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUGGESTED"));
    mvc.perform(get("/api/tips"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1));
    mvc.perform(get("/api/tips/" + todayId())).andExpect(status().isOk());
  }

  @Test
  void aSuggestionIsAcceptedAndItsPosterAndPostAreServed() throws Exception {
    final String id = todayId();
    mvc.perform(get("/api/tips/" + id + "/poster.png")).andExpect(status().isNotFound());
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id));
    mvc.perform(get("/api/tips/" + id + "/poster.png"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.IMAGE_PNG));
    mvc.perform(get("/api/tips/" + id + "/post.txt"))
        .andExpect(status().isOk())
        .andExpect(content().string("A short post."));
    mvc.perform(get("/api/tips/" + id + "/proof.java"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.startsWith(
                        "// Proof for the poster \"Prefer List.of to Arrays.asList\".\n"
                            + "// It runs the poster's example and checks what the poster says"
                            + " about it.\n// Run it: java <this file>\nimport java.util.*;\n")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("\nclass Proof {\n")))
        .andExpect(content().string(org.hamcrest.Matchers.endsWith("}\n")));
    mvc.perform(post("/api/tips/" + id + "/posted"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("POSTED"));
  }

  @Test
  void aPosterWithoutCodeHasNoProofToDownload() throws Exception {
    final String id = todayId();
    chat.replies.add(Samples.GOOD_JSON.replace("\"code\": true", "\"code\": false"));
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id + "/proof.java"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("tip " + id + " has no proof program"));
  }

  @Test
  void aVetoBringsTheNextSuggestionAndATooEarlyActionIsAConflict() throws Exception {
    final String id = todayId();
    mvc.perform(post("/api/tips/" + id + "/posted")).andExpect(status().isConflict());
    mvc.perform(post("/api/tips/" + id + "/retry")).andExpect(status().isConflict());
    mvc.perform(
            post("/api/tips/" + id + "/veto")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"too basic\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUGGESTED"));
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.status").value("VETOED"));
    mvc.perform(post("/api/tips/" + id + "/veto")).andExpect(status().isConflict());
  }

  @Test
  void aFailedTipIsTriedAgain() throws Exception {
    final String id = todayId();
    chat.replies.add(new net.blantz.cloudchat.CloudChatException("down", null));
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.status").value("FAILED"));
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/retry"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("WRITING"));
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.status").value("DRAWN"));
  }

  @Test
  void aPosterVetoWithoutRedrawDropsTheTip() throws Exception {
    final String id = todayId();
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    mvc.perform(
            post("/api/tips/" + id + "/poster-veto")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"wrong\"}"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.status").value("DROPPED"));
  }

  @Test
  void aReasonIsKeptWithoutItsSurroundingSpaceAndAMissingOneIsBlank() throws Exception {
    final String id = todayId();
    mvc.perform(
            post("/api/tips/" + id + "/veto")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"  too basic  \"}"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.reason").value("too basic"));
    final String next = todayId();
    mvc.perform(
            post("/api/tips/" + next + "/veto")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": null}"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + next)).andExpect(jsonPath("$.reason").value(""));
  }

  @Test
  void aVetoWithoutABodyOrAReasonIsStillAVeto() throws Exception {
    final String id = todayId();
    mvc.perform(
            post("/api/tips/" + id + "/veto").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.reason").value(""));
  }

  @Test
  void aPosterIsVetoedAndDrawnAgainOrDropped() throws Exception {
    final String id = todayId();
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(
            post("/api/tips/" + id + "/poster-veto")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"dull\", \"redraw\": true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id));
    mvc.perform(post("/api/tips/" + id + "/poster-veto"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(org.hamcrest.Matchers.not(id)));
    mvc.perform(get("/api/tips/" + id)).andExpect(jsonPath("$.status").value("DROPPED"));
  }

  @Test
  void whenThePoolIsUsedUpThereIsNothingToShow() throws Exception {
    String id = todayId();
    for (int i = 0; i < 5; i++) {
      mvc.perform(
          post("/api/tips/" + id + "/veto").contentType(MediaType.APPLICATION_JSON).content("{}"));
      id = todayId();
    }
    mvc.perform(post("/api/tips/" + id + "/veto")).andExpect(status().isNoContent());
    mvc.perform(get("/api/today")).andExpect(status().isNoContent());
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/nope/accept")).andExpect(status().isNotFound());
  }

  @Test
  void aDroppedPosterWithNothingLeftIsNoContent() throws Exception {
    String id = todayId();
    for (int i = 0; i < 5; i++) {
      mvc.perform(
          post("/api/tips/" + id + "/veto").contentType(MediaType.APPLICATION_JSON).content("{}"));
      id = todayId();
    }
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    mvc.perform(post("/api/tips/" + id + "/poster-veto")).andExpect(status().isNoContent());
  }

  @Test
  void aRequestThatCameThroughTheReverseProxyIsRefusedButAnotherMachineAtHomeIsNot()
      throws Exception {
    mvc.perform(get("/api/today").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/tips").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/tips/x/accept").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/tips/x/poster.png").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/tips/x/proof.java").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/tips/x/post.txt").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/tips/x").header("X-Forwarded-For", "203.0.113.5"))
        .andExpect(status().isForbidden());
    for (final String path :
        new String[] {
          "/api/proposals",
          "/api/proposals/x/accept",
          "/api/proposals/x/reject",
          "/api/proposals/ask"
        }) {
      (path.endsWith("proposals")
              ? mvc.perform(get(path).header("X-Forwarded-For", "203.0.113.5"))
              : mvc.perform(post(path).header("X-Forwarded-For", "203.0.113.5")))
          .andExpect(status().isForbidden());
    }
    for (final String action : new String[] {"retry", "veto", "poster-veto", "posted"}) {
      mvc.perform(post("/api/tips/x/" + action).header("X-Forwarded-For", "203.0.113.5"))
          .andExpect(status().isForbidden());
    }
    mvc.perform(
            get("/api/today")
                .with(
                    r -> {
                      r.setRemoteAddr("10.0.0.99");
                      return r;
                    }))
        .andExpect(status().is2xxSuccessful());
  }

  @Test
  void proposedTopicsAreAskedForAndAnswered() throws Exception {
    mvc.perform(get("/api/proposals")).andExpect(status().isOk()).andExpect(content().json("[]"));
    chat.replies.add(
        "[{\"title\":\"New Idea\",\"point\":\"It helps.\",\"area\":\"core\",\"level\":1,"
            + "\"template\":\"flow\"},{\"title\":\"Other Idea\",\"point\":\"It too.\","
            + "\"area\":\"core\",\"level\":2,\"template\":\"flow\"}]");
    mvc.perform(post("/api/proposals/ask"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].topic.id").value("new-idea"))
        .andExpect(jsonPath("$[0].state").value("PROPOSED"));
    mvc.perform(get("/api/proposals")).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(post("/api/proposals/new-idea/accept"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("ACCEPTED"));
    mvc.perform(post("/api/proposals/other-idea/reject"))
        .andExpect(jsonPath("$.state").value("REJECTED"));
    mvc.perform(get("/api/proposals")).andExpect(content().json("[]"));
    mvc.perform(post("/api/proposals/new-idea/reject")).andExpect(status().isConflict());
    mvc.perform(post("/api/proposals/nope/accept")).andExpect(status().isNotFound());
  }

  @Test
  void aModelThatFailsOrAnswersNothingUsefulIsReported() throws Exception {
    chat.replies.add(new net.blantz.cloudchat.CloudChatException("ollama error: down", null));
    mvc.perform(post("/api/proposals/ask"))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.error").value("ollama error: down"));
    chat.replies.add("nothing");
    mvc.perform(post("/api/proposals/ask"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("the answer was not a JSON array"));
  }

  @Test
  void theProofOfAPreviewPosterSaysToRunItWithPreviewsOn() throws Exception {
    final String id = todayId();
    chat.replies.add(Samples.GOOD_JSON.replace("\"preview\": \"\"", "\"preview\": \"Java 27\""));
    chat.replies.add("OK");
    mvc.perform(post("/api/tips/" + id + "/accept")).andExpect(status().isOk());
    mvc.perform(get("/api/tips/" + id + "/proof.java"))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "// Run it: java --enable-preview --source 27 <this file>\n")));
  }
}
