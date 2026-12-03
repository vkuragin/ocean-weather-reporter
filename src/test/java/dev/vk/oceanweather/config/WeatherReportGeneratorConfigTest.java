package dev.vk.oceanweather.config;

import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.vk.oceanweather.service.EmailTool;
import dev.vk.oceanweather.service.WeatherReportGenerator;
import dev.vk.oceanweather.service.WeatherSearchTool;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

class WeatherReportGeneratorConfigTest {
  private final WeatherSearchTool weather = mock(WeatherSearchTool.class);
  private final EmailTool email = mock(EmailTool.class);
  private final WeatherSearchTool.SearchState search = new WeatherSearchTool.SearchState();
  private final EmailTool.DeliveryState delivery = new EmailTool.DeliveryState();
  private final ChatClient.ChatClientRequestSpec request =
      mock(ChatClient.ChatClientRequestSpec.class, RETURNS_SELF);

  @Test
  void providesOnlyTheWeatherToolAndSearchContextWithoutARecipient() {
    generator().generate("forecast", search, delivery, null);

    verify(request).user("forecast");
    verify(request).tools(weather);
    verify(request).toolContext(Map.of("weatherSearchState", search));
    verify(request).call();
    verifyNoMoreInteractions(request);
  }

  @Test
  void addsTheEmailToolAndRecipientForRequestedDelivery() {
    generator().generate("forecast", search, delivery, "reader@example.com");

    verify(request).tools(weather);
    verify(request).tools(email);
    verify(request).toolContext(Map.of("requestedEmail", "reader@example.com", "deliveryState", delivery));
  }

  private WeatherReportGenerator generator() {
    ChatClient chat = mock(ChatClient.class);
    when(chat.prompt()).thenReturn(request);
    when(request.call()).thenReturn(mock(ChatClient.CallResponseSpec.class));
    return new Config().weatherReportGenerator(chat, weather, email);
  }
}
