package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"spring.profiles.active=render-test"})
@AutoConfigureMockMvc
class RenderTestProfileTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    FirebaseAdmin firebaseAdmin;

    @Test
    void firebaseAdminIsDisabled() {
        assertFalse(firebaseAdmin.isAvailable(), "Firebase Admin must stay disabled in the Render test profile");
    }

    @Test
    void healthIsTheOnlySafePublicResponse() throws Exception {
        String body = mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.service").value("geeta-enterprises-api-test"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.firebaseConfigured").doesNotExist())
                .andExpect(jsonPath("$.projectId").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("geeta-enterprises-db551"));
        assertFalse(body.contains("GOOGLE_APPLICATION_CREDENTIALS"));
        assertFalse(body.contains("private_key"));
        assertFalse(body.contains("service_account"));
    }

    @Test
    void businessAndAuthEndpointsAreNotExposed() throws Exception {
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/customers/test-id")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/quotations")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/invoices")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/sales")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/products")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/workers")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/attendance")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/dashboard/summary")).andExpect(status().isNotFound());
    }

    @Test
    void nonHealthResponsesDoNotLeakInternalConfiguration() throws Exception {
        String body = mockMvc.perform(post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("geeta-enterprises-db551"));
        assertFalse(body.contains("GOOGLE_APPLICATION_CREDENTIALS"));
        assertFalse(body.contains("private_key"));
        assertFalse(body.contains("service_account"));
    }
}
