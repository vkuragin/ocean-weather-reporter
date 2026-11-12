package dev.vk.oceanweather.service;

import dev.vk.oceanweather.model.WeatherRequest;
import org.springframework.stereotype.Component;

@Component
public class ReportDelivery {
  private final EmailTool emailTool;

  public ReportDelivery(EmailTool emailTool) {
    this.emailTool = emailTool;
  }

  Delivery complete(WeatherRequest request, ReportOutcome outcome, boolean emailRequested) {
    EmailTool.DeliveryState state = outcome.deliveryState();
    if (outcome.cached() && emailRequested) {
      emailTool.sendReport(outcome.location(), outcome.report(), request.email(), state);
    }
    if (!emailRequested) {
      return print(Delivery.STDOUT, "Email not configured or disabled.", outcome.report());
    }
    if (state.sentSuccessfully()) {
      return Delivery.EMAIL;
    }
    if (state.error() != null) {
      return print(
          Delivery.EMAIL_FAILED, "Failed to send email: " + state.error() + ".", outcome.report());
    }
    return print(
        Delivery.EMAIL_NOT_SENT, "The AI did not invoke the email tool.", outcome.report());
  }

  private Delivery print(Delivery delivery, String message, String report) {
    System.out.println(message + " Printing report to console:\n" + report);
    return delivery;
  }

  enum Delivery {
    STDOUT("stdout"),
    EMAIL("email"),
    EMAIL_FAILED("email-failed"),
    EMAIL_NOT_SENT("email-not-sent");

    private final String value;

    Delivery(String value) {
      this.value = value;
    }

    String value() {
      return value;
    }
  }
}
