# spring-request-logging-starter

요청 로그 · MDC · 마스킹 스타터

의존성 한 줄만 추가하면 모든 로그 줄에 요청 ID(traceId)가 붙고, 그 ID가 비동기 작업과 다른 서버 호출까지 따라가며, 요청마다 같은 형식의 접근 로그 한 줄이 남습니다. 서비스 코드는 고치지 않습니다.

## 제공하는 기능

| 기능 | 하는 일 |
| --- | --- |
| 요청 ID | `X-Correlation-Id` 헤더를 검증해서 쓰거나 새로 만들어 MDC `traceId`와 응답 헤더에 넣습니다 |
| 비동기 전파 | 컨텍스트의 모든 `ThreadPoolTaskExecutor`에 MDC를 옮기는 데코레이터를 붙입니다 |
| 서버 간 전파 | `RestClient.Builder`, `RestTemplateBuilder`로 만든 클라이언트의 요청에 요청 ID 헤더를 붙입니다 |
| 접근 로그 | 요청마다 logfmt 한 줄을 남깁니다: `http_request method=GET uri=/orders/1 route=/orders/{id} status=200 dur_ms=12` |
| 바디 로그 | 켜면 요청·응답 바디를 상한(기본 1KB)까지 복사해 마스킹한 뒤 `http_body` 한 줄로 남깁니다 |
| 마스킹 | 민감한 키(password, token 등)와 주민등록번호·카드 번호·휴대폰 번호 모양의 값을 가립니다 |

## 사용 방법

```groovy
dependencies {
    implementation 'io.github.rlagnlfo1004:spring-request-logging-starter:0.0.1-SNAPSHOT'
}
```

logback 패턴에 `%X{traceId:-}`를 넣으면 모든 줄에 요청 ID가 찍힙니다.

```xml
<pattern>%d{HH:mm:ss.SSS} %-5level [%X{traceId:-}] %logger{0} - %msg%n</pattern>
```

기본값을 바꿀 때만 설정을 씁니다.

```yaml
platform:
  request-logging:
    enabled: true                      # false면 스타터 전체를 끕니다
    trace-id:
      header: X-Correlation-Id
      mdc-key: traceId
      length: 8
    access-log:
      enabled: true
      slow-threshold: 3s               # 넘으면 WARN
      exclude-prefixes: [/swagger-ui, /v3/api-docs, /actuator]
    body:
      enabled: false
      max-size: 1KB
      content-types: [application/json, application/x-www-form-urlencoded, text/plain]
    masking:
      additional-keys: []
    propagation:
      async: true
      outbound: true
      outbound-hosts: []               # 비우면 모든 호스트에 헤더를 붙입니다
    outbound-log:
      enabled: true                    # 나가는 호출마다 http_client 한 줄
      slow-threshold: 3s               # 넘으면 WARN
```

### 나가는 호출 로그

`RestClient.Builder`, `RestTemplateBuilder`로 만든 클라이언트가 다른 서버나 외부 API를 호출하면, 호출한 쪽에 한 줄이 남습니다. 상대가 이 스타터를 쓰지 않아도 남습니다.

```
http_client method=POST host=api.payments.example uri=/v1/cancel status=200 dur_ms=412
http_client method=GET host=member-api uri=/members/2 status=- dur_ms=3004 error=SocketTimeoutException
```

- `uri`에는 경로만 남기고 쿼리 문자열은 남기지 않습니다. API 키나 토큰이 쿼리에 들어가는 경우가 있기 때문입니다.
- `dur_ms`는 응답 헤더를 받을 때까지의 시간이며, 응답 바디를 읽는 시간은 포함하지 않습니다.
- 응답이 5xx이거나, `slow-threshold`를 넘었거나, 연결 실패·타임아웃으로 예외가 나면 WARN으로 남습니다.
- 로거 이름은 `io.github.rlagnlfo1004.requestlogging.client`입니다.

### 서비스마다 요청 ID 헤더 바꾸기

서비스나 앞단 게이트웨이가 이미 다른 헤더를 쓰고 있으면 `trace-id.header`만 바꿉니다. 받을 때, 응답 헤더로 돌려줄 때, 다른 서버를 부를 때 모두 이 이름을 씁니다.

```yaml
platform:
  request-logging:
    trace-id:
      header: X-Request-Id
```

- 기본값은 `X-Correlation-Id`입니다.
- 서로 호출하는 서비스끼리는 같은 이름을 써야 요청 ID가 이어집니다.
- 비어 있거나 HTTP 헤더 이름에 쓸 수 없는 문자(공백, `:` 등)가 있으면 애플리케이션이 시작할 때 실패합니다.

## 자동으로 적용되지 않는 경우

- `new ThreadPoolTaskExecutor()`가 아닌 `CompletableFuture.supplyAsync`(공용 ForkJoinPool)는 `MdcTaskDecorator.wrap(...)`으로 감쌉니다.
- `RestClient.create()`, `new RestTemplate()`으로 만든 클라이언트에는 `TraceIdPropagationInterceptor`와 `OutboundLogInterceptor`를 직접 등록합니다.
- 서비스 고유의 접근 로그 필드는 `AccessLogFieldContributor` 빈으로 덧붙입니다.

## 요구 사항

- Java 17 이상
- Spring Boot 3.4 이상의 3.x, 또는 Spring Boot 4.x
- 서블릿 기반 웹 애플리케이션(Spring MVC). WebFlux에는 접근 로그 필터가 붙지 않습니다.

Spring Boot 3과 4는 `RestClient`·`RestTemplate` 커스터마이저의 패키지가 다릅니다. 스타터 jar에는 두 버전용 자동 구성이 모두 들어 있고, 서비스의 Spring Boot 버전에 맞는 쪽만 켜집니다. 빌드할 때 Spring Boot 3.4.4와 4.1.0으로 각각 테스트합니다(`./gradlew test boot3Test`).
