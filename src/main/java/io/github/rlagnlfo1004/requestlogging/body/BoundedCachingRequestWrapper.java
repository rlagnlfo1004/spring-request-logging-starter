package io.github.rlagnlfo1004.requestlogging.body;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 요청 바디를 읽는 쪽(컨트롤러, 메시지 컨버터)이 읽어 가는 바이트를 상한까지 옆에 복사해 둔다.
 *
 * 요청 바디는 한 번만 읽을 수 있는 스트림이다. 필터가 먼저 다 읽어 버리면 컨트롤러가 빈 바디를 받는다. 그래서 미리 읽지 않고,
 * 애플리케이션이 읽는 순간 같은 바이트를 버퍼에도 흘려 넣는다(tee). 읽지 않은 바디는 복사되지 않는다.
 */
public class BoundedCachingRequestWrapper extends HttpServletRequestWrapper {

    private final BoundedBuffer buffer;
    private ServletInputStream inputStream;
    private BufferedReader reader;

    public BoundedCachingRequestWrapper(HttpServletRequest request, int limit) {
        super(request);
        this.buffer = new BoundedBuffer(limit);
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
        if (inputStream == null) {
            inputStream = new TeeInputStream(super.getInputStream(), buffer);
        }
        return inputStream;
    }

    @Override
    public BufferedReader getReader() throws IOException {
        if (reader == null) {
            reader = new BufferedReader(new InputStreamReader(getInputStream(), charset()));
        }
        return reader;
    }

    /**
     * 복사해 둔 바디. 폼 요청은 컨테이너가 getParameter 안에서 바디를 직접 읽어 스트림을 거치지 않으므로, 버퍼가 비어
     * 있으면 파라미터로 다시 만든다.
     */
    public String capturedBody() {
        if (buffer.size() == 0 && isForm()) {
            return formFromParameters();
        }
        return buffer.asString(charset());
    }

    public boolean truncated() {
        return buffer.truncated();
    }

    public long totalBytes() {
        return buffer.total();
    }

    private boolean isForm() {
        String type = getContentType();
        return type != null && type.startsWith("application/x-www-form-urlencoded");
    }

    private String formFromParameters() {
        StringJoiner joiner = new StringJoiner("&");
        for (Map.Entry<String, String[]> entry : getParameterMap().entrySet()) {
            for (String value : entry.getValue()) {
                joiner.add(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        }
        return joiner.toString();
    }

    private Charset charset() {
        String encoding = getCharacterEncoding();
        return encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
    }

    private static final class TeeInputStream extends ServletInputStream {

        private final ServletInputStream delegate;
        private final BoundedBuffer buffer;

        TeeInputStream(ServletInputStream delegate, BoundedBuffer buffer) {
            this.delegate = delegate;
            this.buffer = buffer;
        }

        @Override
        public int read() throws IOException {
            int b = delegate.read();
            if (b != -1) {
                buffer.write(b);
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = delegate.read(b, off, len);
            if (n > 0) {
                buffer.write(b, off, n);
            }
            return n;
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            delegate.setReadListener(listener);
        }
    }
}
