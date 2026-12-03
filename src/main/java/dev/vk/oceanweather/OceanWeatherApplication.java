package dev.vk.oceanweather;

import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.retry.annotation.EnableRetry;

@SpringBootApplication
@EnableRetry
public class OceanWeatherApplication {

  public static void main(String[] args) {
    // launch normal web service
    if (new DefaultApplicationArguments(args).getNonOptionArgs().isEmpty()) {
      SpringApplication.run(OceanWeatherApplication.class, args);
      return;
    }

    // run once from CLI with params: location, email
    new SpringApplicationBuilder(OceanWeatherApplication.class, WeatherReportRunner.class)
        .web(WebApplicationType.NONE)
        .properties("spring.grpc.server.enabled=false")
        .run(args)
        .close();
  }
}
