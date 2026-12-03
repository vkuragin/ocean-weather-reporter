package dev.vk.oceanweather.api;

import dev.vk.oceanweather.grpc.v1.GetTaskRequest;
import dev.vk.oceanweather.grpc.v1.SubmitReportRequest;
import dev.vk.oceanweather.grpc.v1.TaskAccepted;
import dev.vk.oceanweather.grpc.v1.TaskStatus;
import dev.vk.oceanweather.grpc.v1.WeatherReport;
import dev.vk.oceanweather.grpc.v1.WeatherServiceGrpc;
import dev.vk.oceanweather.grpc.v1.WeatherTask;
import dev.vk.oceanweather.model.WeatherRequest;
import dev.vk.oceanweather.model.WeatherTaskResponse;
import dev.vk.oceanweather.service.WeatherTaskManager;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.validation.Validator;
import java.util.UUID;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService
public class WeatherGrpcService extends WeatherServiceGrpc.WeatherServiceImplBase {
  private final WeatherTaskManager tasks;
  private final Validator validator;

  public WeatherGrpcService(WeatherTaskManager tasks, Validator validator) {
    this.tasks = tasks;
    this.validator = validator;
  }

  @Override
  public void submitReport(SubmitReportRequest request, StreamObserver<TaskAccepted> observer) {
    var report =
        new WeatherRequest(request.getLocation(), request.hasEmail() ? request.getEmail() : null);
    if (!validator.validate(report).isEmpty()) {
      observer.onError(Status.INVALID_ARGUMENT
          .withDescription("A location is required and email must be valid when provided.")
          .asRuntimeException());
      return;
    }

    var accepted = tasks.submit(report);
    observer.onNext(TaskAccepted.newBuilder()
        .setTaskId(accepted.taskId().toString())
        .setStatusUrl(accepted.statusUrl())
        .setStatus(TaskStatus.valueOf(accepted.status().name()))
        .build());
    observer.onCompleted();
  }

  @Override
  public void getTask(GetTaskRequest request, StreamObserver<WeatherTask> observer) {
    UUID taskId;
    try {
      String id = request.getTaskId();
      taskId = UUID.fromString(id);
      if (!taskId.toString().equalsIgnoreCase(id)) {
        throw new IllegalArgumentException("Noncanonical UUID");
      }
    } catch (IllegalArgumentException ex) {
      observer.onError(
          Status.INVALID_ARGUMENT.withDescription("Expected a task UUID.").asRuntimeException());
      return;
    }
    var task = tasks.status(taskId);
    if (task.isEmpty()) {
      observer.onError(
          Status.NOT_FOUND.withDescription("Weather task not found.").asRuntimeException());
      return;
    }
    observer.onNext(toMessage(task.get()));
    observer.onCompleted();
  }

  private static WeatherTask toMessage(WeatherTaskResponse task) {
    var message = WeatherTask.newBuilder()
        .setTaskId(task.taskId().toString())
        .setStatus(TaskStatus.valueOf(task.status().name()));
    if (task.result() != null) {
      var result = task.result();
      message.setResult(WeatherReport.newBuilder()
          .setLocation(result.location())
          .setReport(result.report())
          .setDelivery(result.delivery()));
    }
    if (task.error() != null) {
      message.setError(task.error());
    }
    return message.build();
  }
}
