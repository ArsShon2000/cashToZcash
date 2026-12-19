package com.cashtozcash.terminal.transaction.api;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Тот же путь, что пройдёт киоск: адрес → купюры (пульт mock) → подтверждение → результат и таймлайн. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    void kioskHappyPath() throws Exception {
        String body = mvc.perform(post("/api/tx").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ACCEPTING"))
                .andReturn().getResponse().getContentAsString();
        String id = mapper.readTree(body).get("id").asText();

        mvc.perform(get("/api/tx/active")).andExpect(jsonPath("$.id").value(id));

        mvc.perform(post("/api/dev/cash/" + id + "/insert").contentType(MediaType.APPLICATION_JSON).content("{\"denomination\":5000}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/tx/" + id))
                .andExpect(jsonPath("$.amountKzt").value(5000))
                .andExpect(jsonPath("$.feeKzt").value(150))
                .andExpect(jsonPath("$.netKzt").value(4850))
                .andExpect(jsonPath("$.amountZec").value("0.03233333"))
                .andExpect(jsonPath("$.amountZecFinal").value(false));

        mvc.perform(post("/api/tx/" + id + "/confirm")).andExpect(status().isAccepted());
        mvc.perform(get("/api/tx/" + id))
                .andExpect(jsonPath("$.state").value("COMPLETED"))
                .andExpect(jsonPath("$.amountZecFinal").value(true))
                .andExpect(jsonPath("$.txid").isString());
        mvc.perform(get("/api/tx/active")).andExpect(status().isNoContent());
        mvc.perform(get("/api/tx/" + id + "/timeline"))
                .andExpect(jsonPath("$", hasSize(greaterThan(5))))
                .andExpect(jsonPath("$[-1].type").value("DONE"));
    }

    @Test
    void errorsComeBackAsJson() throws Exception {
        mvc.perform(post("/api/tx").contentType(MediaType.APPLICATION_JSON).content("{\"address\":\"garbage\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
        mvc.perform(get("/api/tx/00000000-0000-0000-0000-000000000000")).andExpect(status().isNotFound());
        mvc.perform(get("/api/rate"))
                .andExpect(jsonPath("$.kztPerZec").value(150000))
                .andExpect(jsonPath("$.feePercent").value(3))
                .andExpect(jsonPath("$.source").value("fixed"));
    }
}
