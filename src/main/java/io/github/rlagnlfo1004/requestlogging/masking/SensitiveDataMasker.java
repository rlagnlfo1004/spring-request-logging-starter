package io.github.rlagnlfo1004.requestlogging.masking;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 로그로 남기기 전에 민감한 값을 가린다. 두 단계로 동작한다.
 *
 * - 키 기준: JSON 키나 폼·쿼리 파라미터 이름이 민감한 이름이면 값 전체를 **** 로 바꾼다.
 * - 값 형식 기준: 키 이름과 상관없이 주민등록번호·카드 번호·휴대폰 번호 모양의 값은 일부를 가린다.
 *
 * JSON 파서를 쓰지 않고 정규식을 쓴다. 바디는 상한에서 잘리므로 끝이 깨진 JSON 이 자주 들어오는데, 파서는 깨진 JSON 에서
 * 실패하고 정규식은 앞부분이라도 가릴 수 있기 때문이다.
 */
public class SensitiveDataMasker {

    public static final String MASK = "****";

    /** 이름에 이 단어가 들어가면 민감한 키로 본다. newPassword, user_password, refreshToken 도 걸린다. */
    static final List<String> DEFAULT_KEY_FRAGMENTS = List.of("password", "passwd", "secret", "token");

    /** 이름이 정확히 이 값이면 민감한 키로 본다(대소문자 무시). */
    static final List<String> DEFAULT_KEYS = List.of(
            "pwd", "authorization", "cookie", "set-cookie", "apiKey", "api_key", "x-api-key",
            "cardNumber", "card_number", "cvc", "cvv", "residentNo", "resident_no", "rrn");

    private static final Pattern RRN = Pattern.compile("(?<!\\d)(\\d{6})-?([1-4])\\d{6}(?!\\d)");
    private static final Pattern CARD = Pattern.compile("(?<!\\d)(\\d{4})[- ]?\\d{4}[- ]?\\d{4}[- ]?(\\d{4})(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(01[016789])-?(\\d{3,4})-?(\\d{4})(?!\\d)");

    private final String keyRegex;
    private final Pattern jsonField;
    private final Pattern formField;
    private final Pattern exactKey;

    public SensitiveDataMasker(Collection<String> additionalKeys) {
        List<String> exact = new ArrayList<>(DEFAULT_KEYS);
        exact.addAll(additionalKeys);
        StringBuilder alternation = new StringBuilder();
        for (String fragment : DEFAULT_KEY_FRAGMENTS) {
            alternation.append("[\\w.-]*").append(Pattern.quote(fragment)).append("[\\w.-]*|");
        }
        for (String key : exact) {
            alternation.append(Pattern.quote(key)).append('|');
        }
        alternation.setLength(alternation.length() - 1);
        this.keyRegex = "(?:" + alternation + ")";
        // "key" : "값"  또는  "key" : 123 / true / null. 잘린 JSON 에서는 닫는 따옴표가 없을 수 있다.
        this.jsonField = Pattern.compile(
                "(\"" + keyRegex + "\"\\s*:\\s*)(\"(?:[^\"\\\\]|\\\\.)*\"?|[^,}\\]\\s]+)", Pattern.CASE_INSENSITIVE);
        // key=값  (폼 바디, 쿼리 문자열)
        this.formField = Pattern.compile("((?:^|[&?])" + keyRegex + "=)([^&]*)", Pattern.CASE_INSENSITIVE);
        this.exactKey = Pattern.compile(keyRegex, Pattern.CASE_INSENSITIVE);
    }

    /** JSON, 폼, 쿼리 문자열, 일반 텍스트 어디에나 쓸 수 있다. */
    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = replaceValue(jsonField, text, true);
        masked = replaceValue(formField, masked, false);
        masked = RRN.matcher(masked).replaceAll("$1-$2******");
        masked = CARD.matcher(masked).replaceAll("$1-****-****-$2");
        masked = PHONE.matcher(masked).replaceAll("$1-****-$3");
        return masked;
    }

    /** 헤더 이름이 민감하면 값 전체를 가린다. */
    public String maskHeader(String name, String value) {
        return isSensitiveKey(name) ? MASK : mask(value);
    }

    public boolean isSensitiveKey(String key) {
        return key != null && exactKey.matcher(key).matches();
    }

    private static String replaceValue(Pattern pattern, String text, boolean json) {
        Matcher matcher = pattern.matcher(text);
        StringBuilder sb = new StringBuilder(text.length());
        while (matcher.find()) {
            String value = matcher.group(2);
            String replacement = json && value.startsWith("\"") ? "\"" + MASK + "\"" : MASK;
            matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
