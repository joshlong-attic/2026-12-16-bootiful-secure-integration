package com.example.authz;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.authorization.AuthorizationManagerFactories;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.JdbcUserDetailsManager;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.sql.DataSource;
import java.security.Principal;
import java.util.Map;

//@EnableMultiFactorAuthentication(authorities = {

/// /        FactorGrantedAuthority.OTT_AUTHORITY,
/// /        FactorGrantedAuthority.PASSWORD_AUTHORITY
//})
@SpringBootApplication
public class AuthzApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthzApplication.class, args);
    }


    // knowledge (what u know)
    // possessions (what u have)
    // inherence (what u r)

    @Bean
    Customizer<HttpSecurity> securityCustomizer() {

        var amf = AuthorizationManagerFactories
                .multiFactor()
                .requireFactors(FactorGrantedAuthority.OTT_AUTHORITY, FactorGrantedAuthority.PASSWORD_AUTHORITY)
                .build();

        return http -> http
//                .authorizeHttpRequests(a -> a.requestMatchers("/admin").access(amf.hasRole("ADMIN")))
                .webAuthn(a -> a.allowedOrigins("http://localhost:8080")
                        .rpName("bootiful")
                        .rpId("localhost"))
                .oauth2AuthorizationServer(a -> a.oidc(Customizer.withDefaults()))
                .oneTimeTokenLogin(ott -> {
                    ott.tokenGenerationSuccessHandler((request, response, oneTimeToken) -> {

                        response.getWriter().println("you've got console mail!");
                        response.setContentType(MediaType.TEXT_PLAIN_VALUE);

                        IO.println("hello, " + oneTimeToken.getUsername() + ", " +
                                "please go to http://localhost:8080/login/ott?token=" +
                                oneTimeToken.getTokenValue());

                    });
                });
    }

//    @Bean
//    SecurityFilterChain securityFilterChain(HttpSecurity s) {
//        return s
//                .authorizeHttpRequests(a->a.anyRequest().authenticated())
//                .formLogin(Customizer.withDefaults())
//                .httpBasic(Customizer.withDefaults())
//                .build();
//    }


    @Bean
    JdbcUserDetailsManager jdbcUserDetailsManager(DataSource dataSource) {
        var user = new JdbcUserDetailsManager(dataSource);
        user.setEnableUpdatePassword(true);
        return user;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}


// authentication - whos there?
// authorization - what rights do u have?

