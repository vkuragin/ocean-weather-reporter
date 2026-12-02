package dev.vk.oceanweather;

import dev.vk.oceanweather.model.WeatherRequest;
import dev.vk.oceanweather.service.WeatherReportAgent;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.DefaultApplicationArguments;

final class WeatherReportRunner implements CommandLineRunner {
  private final WeatherReportAgent agent;
  private final Validator validator;

  WeatherReportRunner(WeatherReportAgent agent, Validator validator) {
    this.agent = agent;
    this.validator = validator;
  }

  @Override
  public void run(String... args) {
    List<String> inputs = new DefaultApplicationArguments(args).getNonOptionArgs();
    if (inputs.isEmpty() || inputs.size() > 2) {
      throw new IllegalArgumentException(
          "Supply a location and an optional email address. Quote locations containing spaces.");
    }
    WeatherRequest request =
        new WeatherRequest(inputs.getFirst(), inputs.size() == 2 ? inputs.get(1) : null);
    var violations = validator.validate(request);
    if (!violations.isEmpty()) {
      throw new ConstraintViolationException(violations);
    }
    agent.report(request);
  }
}
