package com.example.consumer;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.core.GenericHandler;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.file.dsl.Files;
import org.springframework.integration.file.transformer.FileToStringTransformer;
import org.springframework.messaging.MessageHeaders;

import java.io.File;

@SpringBootApplication
public class ProducerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProducerApplication.class, args);
    }


    // producer -> destination (topic, queue) <- consumer
    // producer -> exchange -> (queue1, queue2,...) <- consumer

    static final String Q = "files";

    @Bean
    Queue queue() {
        return QueueBuilder.durable(Q).build();
    }

    @Bean
    Exchange exchange() {
        return ExchangeBuilder.directExchange(Q).build();
    }

    @Bean
    Binding binding() {
        return BindingBuilder.bind(queue()).to(exchange()).with(Q).noargs();
    }


    @Bean
    IntegrationFlow files(
            @Value("file://${HOME}/Desktop/in") File in,
            AmqpTemplate template
    ) {
        var fileInboundAdapter = Files.inboundAdapter(in).autoCreateDirectory(true);
        var amqpOutboundAdapter = Amqp.outboundAdapter(template).exchangeName(Q).routingKey(Q);
        return IntegrationFlow
                .from(fileInboundAdapter)
//                .filter()
//                .aggregate()
//                .split()
//                .transform()
//                .
                .handle((GenericHandler<File>) (payload, headers) -> {
                    handle(payload, headers);
                    return payload;
                })
                .transform(new FileToStringTransformer())
                .handle(amqpOutboundAdapter)
                .get();
    }

    private void handle(Object payload, MessageHeaders headers) {
        IO.println(payload);
        headers.forEach((k, v) -> IO.println(k + ":" + v));
    }

}
