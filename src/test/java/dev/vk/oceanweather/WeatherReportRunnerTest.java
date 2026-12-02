package dev.vk.oceanweather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.vk.oceanweather.model.WeatherRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeatherReportRunnerTest {

  @Test
  void forwardsTheEmailAndPropagatesReportFailures() {
    List<WeatherRequest> requests = new ArrayList<>();
    var failure = new IllegalStateException("Weather provider unavailable");
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var runner =
          new WeatherReportRunner(
              request -> {
                requests.add(request);
                throw failure;
              },
              factory.getValidator());

      assertThatThrownBy(() -> runner.run("Lisbon", "reader@example.com")).isSameAs(failure);
      assertThat(requests).containsExactly(new WeatherRequest("Lisbon", "reader@example.com"));
    }
  }

  @Test
  void rejectsInvalidArgumentsBeforeGeneratingAReport() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var runner =
          new WeatherReportRunner(
              request -> {
                throw new AssertionError("Unexpected report request");
              },
              factory.getValidator());

      assertThatThrownBy(() -> runner.run("  ")).isInstanceOf(ConstraintViolationException.class);
      assertThatThrownBy(() -> runner.run("Lisbon", "invalid"))
          .isInstanceOf(ConstraintViolationException.class);
      assertThatThrownBy(() -> runner.run("Lisbon", "reader@example.com", "extra"))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
