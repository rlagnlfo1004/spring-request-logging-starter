package io.github.rlagnlfo1004.requestlogging.trace;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 들어온 요청 ID 를 검증해서 쓰거나, 없으면 새로 만든다.
 *
 * 외부에서 받은 값을 그대로 MDC 에 넣으면 줄바꿈으로 가짜 로그 줄을 만들거나(로그 위조), 아주 긴 값으로 로그를
 * 부풀릴 수 있다. 그래서 영문·숫자·. _ - 로 된 64자 이하만 받는다.
 */
public class TraceIdResolver {

    static final Pattern ALLOWED = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final int length;

    public TraceIdResolver(int length) {
        if (length < 1 || length > 32) {
            throw new IllegalArgumentException("trace-id.length 는 1~32 사이여야 합니다: " + length);
        }
        this.length = length;
    }

    /** 들어온 값이 형식에 맞으면 그 값을, 아니면 새 값을 돌려준다. */
    public String resolve(String inbound) {
        if (inbound != null && ALLOWED.matcher(inbound).matches()) {
            return inbound;
        }
        return generate();
    }

    public String generate() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, length);
    }
}
