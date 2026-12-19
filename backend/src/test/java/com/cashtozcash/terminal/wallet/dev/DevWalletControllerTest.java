package com.cashtozcash.terminal.wallet.dev;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DevWalletControllerTest {

    static final String UA = "utest1ggzm6y0ysftdgv2239d2x5l7s083exq2gjkkngqtufv38d52e6j0yu877l5z74ejd9nvx8qcy5ak2q83yrtc04chzxxr88285nhhssnlwmlfzpnv3hgcuqlyyf7wgtx5x4dteutsprsra6yqy09degm3quxrrpel4tct2lkh40kxdpx8kkn9yxh62967rp4n8mzlyj7g782xjy4tupv";

    @Autowired
    MockMvc mvc;

    @Test
    void statusShowsMockBalance() throws Exception {
        mvc.perform(get("/api/dev/wallet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("mock"));
    }

    @Test
    void sendReturnsTxidAndNewBalance() throws Exception {
        mvc.perform(post("/api/dev/wallet/send").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"" + UA + "\",\"amountZec\":0.0412}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.txid").isString())
                .andExpect(jsonPath("$.amountZec").value("0.04120000"));
    }

    @Test
    void mainnetAddressIsRejected() throws Exception {
        mvc.perform(post("/api/dev/wallet/send").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"t1Hsc1LR8yKnbbe3twRp88p6vFfC5t7DLbs\",\"amountZec\":0.01}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }
}
