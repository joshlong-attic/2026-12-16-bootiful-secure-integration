# Bootiful Secure Integration

A JWT travels with a message over RabbitMQ.
The processor checks the JWT before any business code runs.

- `auth` - Spring Authorization Server on `:9090`, which issues the tokens.
- `client` - an OAuth 2 client that logs the user in and publishes a message to the `requests` exchange, with the access token in a `jwt` header.
- `processor` - consumes from the `requests` queue, checks the token, and runs the handler as the authenticated user.

## Processor dependencies

This is the minimum.
The resource server starter already brings in `spring-boot-starter-security`, `spring-web`, and Nimbus, so you don't need to list them.

```kotlin
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-integration")
    implementation("org.springframework.integration:spring-integration-amqp")
    implementation("org.springframework.boot:spring-boot-starter-rabbitmq")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.security:spring-security-messaging")
}
```

Use `spring-boot-starter-rabbitmq`, not `spring-boot-starter-amqp`.
In Boot 4, the `amqp` starter configures the generic AMQP 1.0 client, not the RabbitMQ `ConnectionFactory`.

## Processor configuration

```properties
spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:9090
spring.rabbitmq.host=localhost
spring.rabbitmq.username=myuser
spring.rabbitmq.password=secret
```

## The salient bits

### 1. Let the `jwt` header through

Since Spring Integration 7.2, the inbound AMQP header mapper only maps the standard AMQP headers.
It drops custom headers silently, so you have to opt in to the token header.
Also turn off requeueing: a message with a bad token will never succeed, and requeueing it would loop forever.

```java
var inbound = Amqp.inboundAdapter(connectionFactory, "requests")
        .mappedRequestHeaders(DefaultAmqpHeaderMapper.STANDARD_REQUEST_HEADER_NAME_PATTERN, "jwt")
        .configureContainer(c -> c.defaultRequeueRejected(false));

return IntegrationFlow.from(inbound)
        .channel(secureRequestsChannel)
        .get();
```

### 2. Turn the token into an `Authentication`

A `ChannelInterceptor` reads the raw token and checks it with a `JwtAuthenticationProvider`.
The provider checks the signature against the issuer's JWKS, plus `exp`, `nbf`, and `iss`.
The interceptor then puts the `Authentication` in the header, in place of the raw string.
If the token is missing or invalid, the interceptor throws and the message is rejected.

```java
class JwtAuthenticationInterceptor implements ChannelInterceptor {

    static final String HEADER = "jwt";

    private final JwtAuthenticationProvider provider;

    JwtAuthenticationInterceptor(JwtAuthenticationProvider provider) {
        this.provider = provider;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var header = message.getHeaders().get(HEADER, String.class);
        Assert.hasText(header, "the '" + HEADER + "' header must not be empty");
        var token = header.regionMatches(true, 0, "Bearer ", 0, 7) ? header.substring(7) : header;
        var authentication = this.provider.authenticate(new BearerTokenAuthenticationToken(token));
        return MessageBuilder.fromMessage(message).setHeader(HEADER, authentication).build();
    }
}
```

```java
@Bean
JwtDecoder jwtDecoder(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri) {
    // withIssuerLocation also installs JwtValidators.createDefaultWithIssuer(issuer)
    return NimbusJwtDecoder.withIssuerLocation(issuerUri).build();
}

@Bean
JwtAuthenticationProvider jwtAuthenticationProvider(JwtDecoder jwtDecoder) {
    return new JwtAuthenticationProvider(jwtDecoder);
}
```

### 3. Secure the channel

These three interceptors run in order on the channel in front of your handler:

1. `JwtAuthenticationInterceptor` - raw token to `Authentication`.
2. `SecurityContextChannelInterceptor("jwt")` - puts that `Authentication` into the `SecurityContextHolder` for the handler and clears it afterwards.
3. `AuthorizationChannelInterceptor` - the authorization rule.

```java
@Bean
DirectChannelSpec secureRequestsChannel(JwtAuthenticationInterceptor jwt) {
    return MessageChannels.direct().interceptor(
            jwt,
            new SecurityContextChannelInterceptor(JwtAuthenticationInterceptor.HEADER),
            new AuthorizationChannelInterceptor(AuthenticatedAuthorizationManager.authenticated()));
}

@Bean
IntegrationFlow secureInboundIntegrationFlow(MessageChannel secureRequestsChannel) {
    return IntegrationFlow.from(secureRequestsChannel)
            .handle((payload, headers) -> {
                var name = SecurityContextHolder.getContext().getAuthentication().getName();
                // ... business logic, as `name`
                return null;
            })
            .get();
}
```

Authentication and authorization happen in `preSend`, so a rejected message never reaches the handler.

## Security checklist

What the code above does not cover yet, roughly in order of importance:

- **Remove `System.setProperty("spring.amqp.deserialization.trust.all", "true")`** from `ProcessorApplication.main`.
  It lets any message with `application/x-java-serialized-object` deserialize any class, and that happens in the adapter before the JWT is checked.
  So anyone who can publish to the queue can try a deserialization gadget attack without a token.
  The payload here is a `String`, so you don't need it.
  If you ever do need it, use `spring.amqp.deserialization.trust.packages` or JSON.
- **Don't run anything before the secured channel.** In the processor, the debug `handle(...)` in `inboundIntegrationFlow` runs on unauthenticated messages and prints every header, including the raw bearer token.
  Delete it, or move it after authentication and never log the `jwt` header.
- **Check the audience.** As written, the processor accepts any token from `:9090`, whichever client it was issued to.
  The `JwtDecoder` bean replaces Boot's, so `spring.security.oauth2.resourceserver.jwt.audiences` has no effect.
  Add the check to the decoder yourself: `.validator(JwtValidators.createDefaultWithValidators(new JwtIssuerValidator(issuer), new JwtAudienceValidator(List.of("processor"))))`, or check the `azp`/`client_id` claim in the authorization rule.
- **Authorize, not just authenticate.** `authenticated()` lets any valid token through.
  Use for example `AuthorityAuthorizationManager.hasAuthority("SCOPE_user.write")`, and have the client request that scope.
- **Use TLS to the broker** (`spring.rabbitmq.ssl.enabled=true`).
  The token is a bearer credential and goes over the wire in plain text otherwise.
- **Plan for expiry in the queue.** The token is checked when the message is consumed, not when it is sent.
  If a backlog builds up, tokens expire and those messages are dropped.
  Add a dead letter exchange on `requests` so you can see and replay them.
- **A JWT proves who sent the message, not what it says.** Anyone who has a valid token can attach it to any payload until it expires.
  Keep token lifetimes short, and if you need to prove the payload was not changed, sign the payload too.
