package com.ringwatch.simulator.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class SimulatorConfig {

    @Bean
    public Clock simulatorClock() {
        return Clock.systemUTC();
    }

    @Bean(destroyMethod = "close")
    public ExecutorService scenarioExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    public RestClient ingestionRestClient(RestClient.Builder builder, SimulatorProperties props) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(props.httpConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(props.httpReadTimeout());

        return builder
                .baseUrl(props.ingestionBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}

