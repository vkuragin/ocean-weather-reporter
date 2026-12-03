# Ocean Weather Reporter

A Java 21 application built with Spring Boot and Spring AI that uses OpenAI tools to resolve a requested place,
check proximity to marine forecast grid cells, fetch weather and ocean conditions, and prepare a sourced report.
The REST and gRPC APIs generate reports asynchronously. The command-line runner generates one report per invocation.
Reports are cached in memory and can be sent to a supplied email address.

Weather data is from Open-Meteo; nearby-place suggestions use OpenStreetMap Overpass.

## Run

Install Java 21 and Maven and set `OPENAI_API_KEY`.

### Generate one report

Build the jar and pass the location as a positional argument. Quote names containing spaces.

```shell
mvn package
java -jar target/ocean-weather-reporter-0.0.1-SNAPSHOT.jar "Miami Beach"
```

The command prints one report and exits. To request email delivery, supply the email address
as the second argument. Invalid input or a report generation error gives a nonzero exit status.

### Start the REST and gRPC APIs

Start the application without a location to serve both APIs.

```shell
mvn spring-boot:run
```

REST listens on port `8080` and gRPC on port `9090` by default. Email delivery is enabled by `spring.mail.enabled`, which defaults to `true`.
For email delivery, set `WEATHER_REPORTER_SMTP_USERNAME` and `WEATHER_REPORTER_SMTP_PASSWORD`. The bundled configuration
uses `smtp.gmail.com:587` with SMTP authentication and STARTTLS. Change the `spring.mail` properties in
`src/main/resources/application.yml` to use another SMTP server.

Omit `email` from the request or set `spring.mail.enabled=false` to receive reports without email delivery.
Reports are available in the completed task result; reports without email delivery are also printed to standard output.

## Request

`POST /api/v1/weather/report` creates an asynchronous task and returns `200 OK` with a task ID and polling URL.

```json
{
  "location": "Lisbon, Portugal",
  "email": "optional@example.com"
}
```

`location` must be nonblank. `email` is optional and must be valid when provided. Invalid request fields return `400 Bad Request`.

Example submission response:

```json
{
  "taskId": "550e8400-e29b-41d4-a716-446655440000",
  "statusUrl": "/api/v1/weather/tasks/550e8400-e29b-41d4-a716-446655440000",
  "status": "PENDING"
}
```

Poll `GET /api/v1/weather/tasks/{taskId}`. Tasks normally move from `PENDING` to `RUNNING`, then `SUCCEEDED` or `FAILED`.
Completed tasks include `result.location`, `result.report`, and `result.delivery`; failed tasks include an `error` message.
Unknown task IDs return `404 Not Found`. Background processing failures are recorded in the task rather than returned
as an error response to the original POST. If the task cannot be queued, it is marked `FAILED`, although the submission
response still reports `PENDING`.

A location outside `agent.max-coastal-distance-km` (default `30` km) becomes a failed task with nearby coastal
suggestions when available. Suggestions are searched within `agent.suggestion-radius-km` (default `100` km),
ranked by distance to the nearest marine grid cell, and limited by `agent.suggestion-count` (default `3`).

## gRPC

The service contract is in `src/main/proto/weather.proto`. From the repository root, submit a report with `grpcurl`:

```shell
grpcurl -plaintext -import-path src/main/proto -proto weather.proto -d '{"location":"Lisbon, Portugal"}' localhost:9090 oceanweather.v1.WeatherService/SubmitReport
```

The response includes the task ID, its initial `PENDING` status, and a REST polling URL. Use the returned ID in `GetTask`:

```shell
grpcurl -plaintext -import-path src/main/proto -proto weather.proto -d '{"taskId":"550e8400-e29b-41d4-a716-446655440000"}' localhost:9090 oceanweather.v1.WeatherService/GetTask
```

Both APIs share task IDs. Invalid report fields or a malformed UUID return `INVALID_ARGUMENT`.
A well-formed UUID with no matching task returns `NOT_FOUND`. If report generation fails,
`GetTask` returns a successful RPC with task status `FAILED` and the error message.

## Report generation and delivery

For a cache miss, the model is instructed to call `search_weather_and_ocean` before writing the report. The service
requires a successful weather search before accepting the generated report. The weather tool is always available.
When email is requested and enabled, the service also registers `send_email` and instructs the model to call it.
The recipient is kept in tool context rather than supplied as a model-generated argument.

Cached reports skip the model and weather API calls. When email is requested for a cached report, the service calls
the email delivery path directly.

The task result uses these delivery values:

| `result.delivery` | Meaning |
| --- | --- |
| `email` | The report was sent by email. |
| `stdout` | Email was omitted or disabled; the report was printed to standard output. |
| `email-failed` | Email delivery failed after retries; the report was printed to standard output. |
| `email-not-sent` | The model did not invoke the email tool; the report was printed to standard output. |

Email delivery failure normally leaves the task `SUCCEEDED` with the report available in `result`.

## Configuration

Configure application properties in `src/main/resources/application.yml`.

| Property | Bundled default |
| --- | --- |
| `server.port` | `8080` |
| `spring.grpc.server.port` | `9090` |
| `spring.ai.openai.chat.options.model` | `gpt-4o-mini` |
| `spring.ai.openai.chat.options.temperature` | `0.2` |
| `agent.retry.max-attempts` | `3` |
| `agent.retry.delay-ms` | `1000` |
| `agent.retry.multiplier` | `1.5` |
| `open-meteo.weather-forecast-days` | `3` |
| `open-meteo.marine-forecast-days` | `1` |
| `open-meteo.marine-cell-selection` | `sea` |
| `open-meteo.connect-timeout-ms` | `3000` |
| `open-meteo.read-timeout-ms` | `10000` |

The OpenAI API key is read from `OPENAI_API_KEY`. The model is configured by
`spring.ai.openai.chat.options.model`; the YAML does not define an `OPENAI_MODEL` placeholder.

The `agent.retry` settings govern Open-Meteo, Overpass, and email retries. Open-Meteo retries connection failures
and upstream 5xx responses. Overpass retries runtime failures and returns no suggestions when attempts are exhausted;
email retries exceptions before reporting delivery failure. Spring AI's separate model retry policy is configured
under `spring.ai.retry`, with `3` attempts and backoff starting at `1` second, multiplied by `2`, up to `10` seconds.

Open-Meteo endpoints are configurable under `open-meteo.geocoding-url`, `open-meteo.weather-url`, and
`open-meteo.marine-url`. Weather requests use explicit Celsius and km/h units and automatic time zone selection.

## In-memory state

The report cache key combines the requested location, trimmed and lowercased, with the current UTC date.
A cache hit reuses the resolved location and generated report. Different spellings or aliases are separate keys,
and concurrent cache misses can generate duplicate reports.

The task registry and report cache are local to each application instance and are cleared on restart.
Old entries are not automatically removed; a new UTC date prevents reuse of older reports without deleting them.

## Logging and data sources

The service logs requested locations, coastal-distance decisions, complete prompts, generated reports, and delivery
results. Request logging records email presence, while email delivery logs include the recipient address.
Configure log retention and access for this content.

The nearest marine grid-cell coordinate is used as an approximation of distance to shore. This service is informational;
marine forecast grids and public geodata are not suitable for navigation or safety decisions.

---
the following sections should not be touched by LLMs ever
## TODO 

- [x] Async post/status
- [X] Send email as AI tool
- [X] Web search as AI tool
- [X] AI Agent controls flow
- [X] Normalize location name
- [X] Store location/date for future similar requests (in-memory)
