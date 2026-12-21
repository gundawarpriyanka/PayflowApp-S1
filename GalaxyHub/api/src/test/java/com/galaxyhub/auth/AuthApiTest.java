package com.galaxyhub.auth;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.galaxyhub.support.IntegrationTestBase;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiTest extends IntegrationTestBase {

    @Test
    void registerLoginMeLogout() throws Exception {
        Cookie session = register("asha@example.com");
        mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("asha@example.com"))
                .andExpect(jsonPath("$.customerRef").value(matchesPattern("GH-CUST-\\d{6}")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ASHA@example.com\",\"password\":\"Passw0rd!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("gh_session=")))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")))
                .andExpect(jsonPath("$.name").value("Asha Rao"));

        mvc.perform(post("/api/auth/logout").cookie(session).header(CSRF, CSRF_VALUE))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
    }

    @Test
    void errorsUseUniformShape() throws Exception {
        register("dup@example.com");
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X Y\",\"email\":\"dup@example.com\",\"password\":\"Passw0rd!\",\"mobile\":\"9876543210\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("email_taken"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("invalid_credentials"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"email\":\"bad\",\"password\":\"short\",\"mobile\":\"123\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("validation_error"))
                .andExpect(jsonPath("$.error.fields.email").exists());
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("unauthorized"));
        mvc.perform(get("/api/auth/me").cookie(new Cookie("gh_session", "forged.token.value")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void csrfHeaderRequiredForCookieStateChanges() throws Exception {
        Cookie session = register("csrf@example.com");
        mvc.perform(post("/api/cart/items").cookie(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"TS-256-BLK\",\"quantity\":1}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("csrf_rejected"));
        mvc.perform(web(post("/api/cart/items"), session, "{\"sku\":\"TS-256-BLK\",\"quantity\":1}"))
                .andExpect(status().isOk());
    }

    @Test
    void profileUpdate() throws Exception {
        Cookie session = register("profile@example.com");
        mvc.perform(web(put("/api/profile"), session, "{\"name\":\"Asha R\",\"mobile\":\"+91 91234 56789\",\"addressLine1\":\"1 Main St\","
                        + "\"city\":\"Pune\",\"state\":\"Maharashtra\",\"pincode\":\"411001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobile").value("9123456789"))
                .andExpect(jsonPath("$.pincode").value("411001"));
        mvc.perform(get("/api/profile").cookie(session)).andExpect(jsonPath("$.city").value("Pune"));
    }
}
