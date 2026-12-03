package dev.vk.oceanweather.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import dev.vk.oceanweather.grpc.v1.GetTaskRequest;
import dev.vk.oceanweather.grpc.v1.SubmitReportRequest;
import dev.vk.oceanweather.grpc.v1.TaskStatus;
import dev.vk.oceanweather.grpc.v1.WeatherServiceGrpc;
import dev.vk.oceanweather.grpc.v1.WeatherTask;
import dev.vk.oceanweather.model.WeatherRequest;
import dev.vk.oceanweather.model.WeatherResponse;
import dev.vk.oceanweather.model.WeatherTaskAccepted;
import dev.vk.oceanweather.model.WeatherTaskResponse;
import dev.vk.oceanweather.model.WeatherTaskStatus;
import dev.vk.oceanweather.service.WeatherReportAgent;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.grpc.server.port=0", "spring.ai.openai.api-key=test"})
class WeatherGrpcServiceTest {
  @MockitoBean WeatherReportAgent agent;
  @Autowired GrpcServerLifecycle server;
  @LocalServerPort int httpPort;
  private ManagedChannel channel;
  private WeatherServiceGrpc.WeatherServiceBlockingStub grpc;
  private RestClient rest;

  @BeforeEach
  void connect() {
    channel = ManagedChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
    grpc = WeatherServiceGrpc.newBlockingStub(channel).withDeadlineAfter(10, TimeUnit.SECONDS);
    rest = RestClient.create("http://localhost:" + httpPort);
  }

  @AfterEach
  void disconnect() throws InterruptedException {
    channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
  }

  @Test
  void submitsOverGrpcAndReadsTheCompletedReportThroughBothApis() {
    var report = new WeatherResponse("Lisbon, Portugal", "Sunny.", "email");
    when(agent.report(new WeatherRequest("Lisbon", "reader@example.com"))).thenReturn(report);
    var accepted = grpc.submitReport(SubmitReportRequest.newBuilder()
        .setLocation("Lisbon").setEmail("reader@example.com").build());
    assertThat(accepted.getStatus()).isEqualTo(TaskStatus.PENDING);
    assertThat(accepted.getStatusUrl()).isEqualTo("/api/v1/weather/tasks/" + accepted.getTaskId());

    await().untilAsserted(() -> {
      WeatherTask task = getTask(accepted.getTaskId());
      assertThat(task.getStatus()).isEqualTo(TaskStatus.SUCCEEDED);
      assertThat(task.getTaskId()).isEqualTo(accepted.getTaskId());
      assertThat(task.getResult().getLocation()).isEqualTo(report.location());
      assertThat(task.getResult().getReport()).isEqualTo(report.report());
      assertThat(task.getResult().getDelivery()).isEqualTo(report.delivery());
      assertThat(task.hasError()).isFalse();
    });

    var task = rest.get().uri(accepted.getStatusUrl()).retrieve().body(WeatherTaskResponse.class);
    assertThat(task.status()).isEqualTo(WeatherTaskStatus.SUCCEEDED);
    assertThat(task.result()).isEqualTo(report);
  }

  @Test
  void readsFailedRestTaskOverGrpc() {
    var request = new WeatherRequest("Inland", null);
    when(agent.report(request)).thenThrow(new IllegalArgumentException("Too far from the coast"));
    var accepted = rest.post().uri("/api/v1/weather/report").body(request)
        .retrieve().body(WeatherTaskAccepted.class);

    await().untilAsserted(() -> {
      WeatherTask task = getTask(accepted.taskId().toString());
      assertThat(task.getStatus()).isEqualTo(TaskStatus.FAILED);
      assertThat(task.getError()).isEqualTo("Too far from the coast");
      assertThat(task.hasResult()).isFalse();
    });
  }

  @ParameterizedTest
  @CsvSource({"' ',reader@example.com", "Lisbon,invalid"})
  void rejectsInvalidReport(String location, String email) {
    var request = SubmitReportRequest.newBuilder().setLocation(location).setEmail(email).build();
    var error = assertThrows(StatusRuntimeException.class, () -> grpc.submitReport(request));
    assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "invalid", "1-1-1-1-1"})
  void rejectsMalformedId(String id) {
    var error = assertThrows(StatusRuntimeException.class, () -> getTask(id));
    assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
  }

  @Test
  void reportsUnknownTask() {
    var error = assertThrows(StatusRuntimeException.class, () -> getTask(UUID.randomUUID().toString()));
    assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
  }

  private WeatherTask getTask(String id) {
    return grpc.getTask(GetTaskRequest.newBuilder().setTaskId(id).build());
  }
}
