package dev.vk.oceanweather.config;

import dev.vk.oceanweather.service.EmailTool;
import dev.vk.oceanweather.service.InMemoryWeatherReportCache;
import dev.vk.oceanweather.service.WeatherReportCache;
import dev.vk.oceanweather.service.WeatherReportGenerator;
import dev.vk.oceanweather.service.WeatherSearchTool;
import java.time.Clock;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({AgentProperties.class, OpenMeteoProperties.class})
public class Config {

  @Bean
  public ChatClient openAiChatClient(ChatClient.Builder builder) {
    return builder.build();
  }

  @Bean
  public Clock weatherReportCacheClock() {
    return Clock.systemUTC();
  }

  @Bean
  public WeatherReportCache weatherReportCache(Clock weatherReportCacheClock) {
    return new InMemoryWeatherReportCache(weatherReportCacheClock);
  }

  @Bean
  public WeatherReportGenerator weatherReportGenerator(
      ChatClient openAiChatClient, WeatherSearchTool weatherSearchTool, EmailTool emailTool) {
    return (prompt, searchState, deliveryState, requestedEmail) -> {
      var request =
          openAiChatClient
              .prompt()
              .user(prompt)
              .tools(weatherSearchTool)
              .toolContext(Map.of("weatherSearchState", searchState));
      if (requestedEmail != null && !requestedEmail.isBlank()) {
        request =
            request.tools(emailTool)
                .toolContext(Map.of("requestedEmail", requestedEmail, "deliveryState", deliveryState));
      }
      return request.call().content();
    };
  }

  @Bean
  public RestClient openMeteoRestClient(
      RestClient.Builder builder, OpenMeteoProperties properties) {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(properties.connectTimeoutMs());
    requestFactory.setReadTimeout(properties.readTimeoutMs());
    return builder.requestFactory(requestFactory).build();
  }

  @Bean
  public TaskExecutor weatherTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(4);
    executor.setMaxPoolSize(8);
    executor.setQueueCapacity(100);
    executor.setThreadNamePrefix("weather-task-");
    executor.initialize();
    return executor;
  }
}
