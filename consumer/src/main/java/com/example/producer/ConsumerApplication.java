package com.example.producer;

import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.MessagingException;

@SpringBootApplication
public class ConsumerApplication {

	public static void main(String[] args) {
		SpringApplication.run(ConsumerApplication.class, args);
	}

}

@Configuration
class InboundAmqpIntegrationFlowConfiguration {

	@Bean
	IntegrationFlow inbound (ConnectionFactory connectionFactory){
		return IntegrationFlow
				.from(Amqp.inboundAdapter(connectionFactory , "files"))
				.handle(message -> IO.println("got " +message.getPayload()))
				.get();
	}
}