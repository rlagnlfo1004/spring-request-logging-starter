package io.github.rlagnlfo1004.requestlogging.web;

import java.util.Map;

/** logfmt(key=value key2="공백 있는 값") 한 줄을 만든다. Loki 에서 | logfmt 로 바로 파싱된다. */
public final class Logfmt {

    private Logfmt() {
    }

    public static String line(String event, Map<String, Object> fields) {
        StringBuilder sb = new StringBuilder(event);
        fields.forEach((key, value) -> {
            if (value != null) {
                sb.append(' ').append(key).append('=').append(value(String.valueOf(value)));
            }
        });
        return sb.toString();
    }

    /** 공백·따옴표·등호가 있거나 비어 있으면 따옴표로 감싸고, 줄바꿈은 이스케이프해서 한 줄이 깨지지 않게 한다. */
    static String value(String raw) {
        boolean quote = raw.isEmpty();
        StringBuilder sb = new StringBuilder(raw.length() + 2);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '"' -> { sb.append("\\\""); quote = true; }
                case '\\' -> { sb.append("\\\\"); quote = true; }
                case '\n' -> { sb.append("\\n"); quote = true; }
                case '\r' -> { sb.append("\\r"); quote = true; }
                case '\t' -> { sb.append("\\t"); quote = true; }
                case ' ', '=' -> { sb.append(c); quote = true; }
                default -> sb.append(c);
            }
        }
        return quote ? '"' + sb.toString() + '"' : sb.toString();
    }
}
