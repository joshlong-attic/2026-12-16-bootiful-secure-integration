package com.example.processor;

import org.jspecify.annotations.Nullable;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.amqp.support.DefaultAmqpHeaderMapper;
import org.springframework.integration.core.GenericHandler;
import org.springframework.integration.dsl.DirectChannelSpec;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.dsl.MessageChannels;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.messaging.access.intercept.AuthorizationChannelInterceptor;
import org.springframework.security.messaging.context.SecurityContextChannelInterceptor;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.util.Assert;

@SpringBootApplication
public class ProcessorApplication {

    public static void main(String[] args) {
        System.setProperty("spring.amqp.deserialization.trust.all", "true");
        SpringApplication.run(ProcessorApplication.class, args);
    }

}

@Configuration
class InboundIntegrationFlowConfiguration {

    @Bean
    Exchange exchange() {
        return ExchangeBuilder.directExchange("requests").build();
    }

    @Bean
    Binding binding() {
        return BindingBuilder.bind(requestsQueue()).to(exchange()).with("requests").noargs();
    }

    @Bean
    Queue requestsQueue() {
        return QueueBuilder.durable("requests").build();
    }

    @Bean
    IntegrationFlow inboundIntegrationFlow(
            MessageChannel secureRequestsChannel,
            ConnectionFactory connectionFactory) {
        var inboundAdapter = Amqp.inboundAdapter(connectionFactory, "requests")
                // since Spring Integration 7.2 the inbound mapper only maps standard AMQP headers;
                // user-defined headers must be opted in explicitly
                .mappedRequestHeaders(DefaultAmqpHeaderMapper.STANDARD_REQUEST_HEADER_NAME_PATTERN,
                        JwtAuthenticationInterceptor.HEADER)
                // a message with a missing or invalid token will never succeed, so don't requeue it forever
                .configureContainer(c -> c.defaultRequeueRejected(false));
        return IntegrationFlow //
                .from(inboundAdapter) //
                .handle(new GenericHandler<Object>() {
                    @Override
                    public @Nullable Object handle(Object payload, MessageHeaders headers) {
                        headers.forEach((k, v) -> IO.println(k + '=' + v));
                        return payload;
                    }
                })
//                .filter(_ -> false) //
                .channel(secureRequestsChannel)//
                .get();
    }

    @Bean
    IntegrationFlow secureInboundIntegrationFlow() {
        return IntegrationFlow
                .from(secureRequestsChannel(null, null, null))
                .handle((payload, headers) -> {
                    IO.println("hello, " + SecurityContextHolder.getContext().getAuthentication().getName()+"!");
                    headers.forEach((k, v) -> IO.println(k + "::" + v));
                    return null;
                })
                .get();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri) {
        return NimbusJwtDecoder.withIssuerLocation(issuerUri).build();
    }

    @Bean
    JwtAuthenticationProvider jwtAuthenticationProvider(JwtDecoder jwtDecoder) {
        return new JwtAuthenticationProvider(jwtDecoder);
    }


    @Bean
    AuthorizationChannelInterceptor authorizationChannelInterceptor() {
        return new AuthorizationChannelInterceptor(AuthenticatedAuthorizationManager.authenticated());
    }

    @Bean
    SecurityContextChannelInterceptor securityContextChannelInterceptor() {
        return new SecurityContextChannelInterceptor(JwtAuthenticationInterceptor.HEADER);
    }

    @Bean
    DirectChannelSpec secureRequestsChannel(
            JwtAuthenticationInterceptor jwtAuthenticationInterceptor,
            SecurityContextChannelInterceptor securityContextChannelInterceptor,
            AuthorizationChannelInterceptor authorizationChannelInterceptor) {
        return MessageChannels.direct()
                .interceptor(
                        jwtAuthenticationInterceptor,
                        securityContextChannelInterceptor,
                        authorizationChannelInterceptor
                );
    }

    @Bean
    JwtAuthenticationInterceptor jwtAuthenticationInterceptor(JwtAuthenticationProvider authenticationProvider) {
        return new JwtAuthenticationInterceptor(JwtAuthenticationInterceptor.HEADER, authenticationProvider);
    }


}

class JwtAuthenticationInterceptor implements ChannelInterceptor {

    static final String HEADER = "jwt";

    private final String headerName;
    private final JwtAuthenticationProvider jwtAuthenticationProvider;

    JwtAuthenticationInterceptor(String headerName, JwtAuthenticationProvider jwtAuthenticationProvider) {
        this.headerName = headerName;
        this.jwtAuthenticationProvider = jwtAuthenticationProvider;
    }

    @Override
    public @Nullable Message<?> preSend(Message<?> message, MessageChannel channel) {
        var authorization = message.getHeaders().get(this.headerName, String.class);
        Assert.hasText(authorization, "the '" + this.headerName + "' must not be null");
        var tokenValue = authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                ? authorization.substring(7) : authorization;
        // throws an AuthenticationException if the JWT is invalid or expired
        var authenticated = this.jwtAuthenticationProvider.authenticate(new BearerTokenAuthenticationToken(tokenValue));
        return MessageBuilder
                .fromMessage(message)
                .setHeader(this.headerName, authenticated)
                .build();
    }
}