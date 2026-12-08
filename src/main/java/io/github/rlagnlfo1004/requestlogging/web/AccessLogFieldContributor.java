package io.github.rlagnlfo1004.requestlogging.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;

/**
 * 접근 로그 한 줄에 서비스 고유의 필드를 덧붙이는 확장 지점이다.
 *
 * 예를 들어 DB 라우팅 횟수처럼 한 서비스에만 있는 값은 스타터에 넣지 않고, 서비스가 이
 * 인터페이스를 빈으로 등록해서 붙인다. 넣은 순서대로 key=value 로 이어 붙인다.
 */
@FunctionalInterface
public interface AccessLogFieldContributor {

    void contribute(HttpServletRequest request, HttpServletResponse response, Map<String, Object> fields);
}
