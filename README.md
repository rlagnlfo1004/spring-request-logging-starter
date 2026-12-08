# spring-request-logging-starter

요청 로그 · MDC · 마스킹 스타터

여러 서버가 같은 형식으로 요청 로그를 남기고, 개인정보를 같은 규칙으로 가리게 합니다.

## 제공할 기능

- 모든 로그 줄에 requestId를 붙이는 MDC 필터
- 요청·응답 로그 형식과 크기 제한
- 개인정보 마스킹 규칙
- 공통 logback 설정

## 사용 방법

```groovy
dependencies {
    implementation 'io.github.rlagnlfo1004:spring-request-logging-starter:0.0.1-SNAPSHOT'
}
```

```yaml
platform:
  request-logging:
    enabled: true   # false 면 자동 설정을 끈다
```

## 요구 사항

- Java 21
- Spring Boot 4.1

## 상태

초기 구성 단계입니다. 자동 설정 뼈대와 켜기·끄기 프로퍼티만 있습니다.
