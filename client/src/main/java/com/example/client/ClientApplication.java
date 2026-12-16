package com.example.client;

import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.amqp.dsl.AmqpOutboundChannelAdapterSpec;
import org.springframework.integration.dsl.DirectChannelSpec;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.dsl.MessageChannels;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;

@SpringBootApplication
public class ClientApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClientApplication.class, args);
    }

    static final String Q = "requests";

    @Bean
    IntegrationFlow outboundAmqpAdapter (AmqpTemplate amqpTemplate){
        var messageHandlerSpec = Amqp
                .outboundAdapter(amqpTemplate)
                .routingKey(Q)
                .exchangeName( Q);
        return IntegrationFlow
                .from(out())
                .handle(messageHandlerSpec)
                .get();
    }

    @Bean
    DirectChannelSpec out() {
        return MessageChannels.direct();
    }

}

@Controller
@ResponseBody
class ClientController {

    private final MessageChannel out;

    ClientController(MessageChannel out) {
        this.out = out;
    }

    @GetMapping("/")
    Map<String, Object> send(@RegisteredOAuth2AuthorizedClient ("spring") OAuth2AuthorizedClient client) {
        var token = client.getAccessToken().getTokenValue();
        var msg = MessageBuilder
                .withPayload("josh")
                .setHeader("jwt",  token)
                .build();
        this.out.send(msg);
        return Map.of("sent", true);
    }
}