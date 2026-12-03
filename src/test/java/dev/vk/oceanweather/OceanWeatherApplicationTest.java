package dev.vk.oceanweather;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vk.oceanweather.model.WeatherRequest;
import dev.vk.oceanweather.model.WeatherResponse;
import dev.vk.oceanweather.service.WeatherReportAgent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.context.WebApplicationContext;

@ExtendWith(OutputCaptureExtension.class)
class OceanWeatherApplicationTest {
  private static final String TEST_API_KEY = "--spring.ai.openai.api-key=test";

  @Test
  void runsOneReportAndClosesTheNonWebContext(CapturedOutput output) {
    try (var context = launch("Miami Beach", TEST_API_KEY)) {
      assertThat(context).isNotInstanceOf(WebApplicationContext.class);
      assertThat(context.isActive()).isFalse();
      assertThat(output.getOut())
          .containsOnlyOnce("Requested " + new WeatherRequest("Miami Beach", null));
    }
  }

  @Test
  void startsTheHttpApiWhenOnlySpringOptionsAreSupplied() {
    try (var context = launch(TEST_API_KEY, "--server.port=0", "--spring.grpc.server.port=0")) {
      assertThat(context).isInstanceOf(WebApplicationContext.class);
      assertThat(context.isActive()).isTrue();
      assertThat(context.getBeansOfType(WeatherReportRunner.class)).isEmpty();
    }
  }

  private ConfigurableApplicationContext launch(String... args) {
    return SpringApplication.from(OceanWeatherApplication::main)
        .with(TestReports.class)
        .run(args)
        .getApplicationContext();
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class TestReports {
    @Bean
    @Primary
    WeatherReportAgent testReportAgent() {
      return request -> {
        System.out.println("Requested " + request);
        return new WeatherResponse(request.location(), "Test forecast", "stdout");
      };
    }
  }
}
