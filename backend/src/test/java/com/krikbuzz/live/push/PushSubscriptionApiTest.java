package com.krikbuzz.live.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class PushSubscriptionApiTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired PushSubscriptionRepository subscriptions;
    private String body(Object value)throws Exception{return json.writeValueAsString(value);}
    private String token(String email)throws Exception{
        String r=mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body(Map.of("email",email,"password","password123","name","Push fan"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(); return json.readTree(r).get("token").asText();
    }
    @Test void savesAndDeletesOnlyOwnedHttpsSubscription()throws Exception{
        String auth=token("push-"+UUID.randomUUID()+"@example.com");
        var sub=Map.of("endpoint","https://fcm.googleapis.com/fcm/send/test-subscription","p256dh","AQID","auth","BAUG");
        mvc.perform(get("/api/push/vapid").header("Authorization","Bearer "+auth)).andExpect(status().isOk());
        mvc.perform(post("/api/push/subscriptions").header("Authorization","Bearer "+auth).contentType(MediaType.APPLICATION_JSON).content(body(sub))).andExpect(status().isOk());
        assertThat(subscriptions.findByEndpoint((String)sub.get("endpoint"))).isPresent();
        mvc.perform(delete("/api/push/subscriptions").header("Authorization","Bearer "+auth).contentType(MediaType.APPLICATION_JSON).content(body(sub))).andExpect(status().isOk());
        assertThat(subscriptions.findByEndpoint((String)sub.get("endpoint"))).isEmpty();
    }
    @Test void rejectsNonHttpsEndpoint()throws Exception{
        String auth=token("push-"+UUID.randomUUID()+"@example.com");
        mvc.perform(post("/api/push/subscriptions").header("Authorization","Bearer "+auth).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("endpoint","http://bad.test","p256dh","AQID","auth","BAUG"))))
                .andExpect(status().isBadRequest());
    }

    @Test void rejectsUntrustedHttpsEndpointToPreventServerSideRequestsToArbitraryHosts()throws Exception{
        String auth=token("push-"+UUID.randomUUID()+"@example.com");
        mvc.perform(post("/api/push/subscriptions").header("Authorization","Bearer "+auth).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("endpoint","https://127.0.0.1/internal","p256dh","AQID","auth","BAUG"))))
                .andExpect(status().isBadRequest());
    }

    @Test void vapidStatusIsExplicitlyUnconfiguredWithoutCredentials() throws Exception {
        String auth=token("push-"+UUID.randomUUID()+"@example.com");
        mvc.perform(get("/api/push/vapid").header("Authorization","Bearer "+auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.publicKey").doesNotExist());
    }
}
