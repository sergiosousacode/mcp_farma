package br.com.mcpfarma.promocao;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
class PromocaoConfig {

    @Bean
    Clock promocaoClock() {
        return Clock.systemUTC();
    }
}
