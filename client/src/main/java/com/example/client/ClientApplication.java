package com.example.client;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.security.oauth2.client.web.client.support.OAuth2RestClientHttpServiceGroupConfigurer;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.registry.ImportHttpServices;

@ImportHttpServices(MessageClient.class)
@SpringBootApplication
public class ClientApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClientApplication.class, args);
    }

    @Bean
    OAuth2RestClientHttpServiceGroupConfigurer oAuth2RestClientHttpServiceGroupConfigurer(
            OAuth2AuthorizedClientManager auth2AuthorizedClientManager) {
        return OAuth2RestClientHttpServiceGroupConfigurer.from(auth2AuthorizedClientManager);
    }
}

@ClientRegistrationId("spring")
interface MessageClient {

    @GetExchange("http://localhost:8081")
    Message get();
}

@Controller
@ResponseBody
class MessageController {

    private final MessageClient mc;

    MessageController(MessageClient mc) {
        this.mc = mc;
    }

    @GetMapping("/message")
    Message get(
            //        @RegisteredOAuth2AuthorizedClient("spring") OAuth2AuthorizedClient client
    ) {
//        var token = client.getAccessToken().getTokenValue();
        return this.mc.get();
    }
}

record Message(String message) {
}

/*
@Component
class MessageClient {

    private final RestClient http;

    MessageClient(RestClient.Builder http,
                  OAuth2AuthorizedClientManager auth2AuthorizedClientManager) {
        var interceptor = new OAuth2ClientHttpRequestInterceptor(auth2AuthorizedClientManager);
        interceptor.setClientRegistrationIdResolver((x) -> "spring");
        this.http = http
                .requestInterceptor(interceptor)
                .build();
    }

    Message get () {
        return this.http
                .get()
                .uri("http://localhost:8081")
//                .headers(h -> h.setBearerAuth(at))
                .retrieve()
                .body(Message.class);
    }
}*/