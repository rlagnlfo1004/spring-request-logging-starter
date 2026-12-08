package io.github.rlagnlfo1004.requestlogging.body;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 응답 바디를 클라이언트로 그대로 흘려보내면서, 같은 바이트를 상한까지만 옆에 복사해 둔다.
 *
 * Spring 의 ContentCachingResponseWrapper 는 응답 전체를 메모리에 모았다가 마지막에 한꺼번에 내보낸다. 큰 파일
 * 다운로드도 통째로 메모리에 올라가므로, 여기서는 바로 내보내고(스트리밍 유지) 복사만 상한까지 한다.
 */
public class BoundedCachingResponseWrapper extends HttpServletResponseWrapper {

    private final BoundedBuffer buffer;
    private ServletOutputStream outputStream;
    private PrintWriter writer;

    public BoundedCachingResponseWrapper(HttpServletResponse response, int limit) {
        super(response);
        this.buffer = new BoundedBuffer(limit);
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        if (writer != null) {
            throw new IllegalStateException("getWriter() 를 이미 호출했습니다.");
        }
        if (outputStream == null) {
            outputStream = new TeeOutputStream(super.getOutputStream(), buffer);
        }
        return outputStream;
    }

    @Override
    public PrintWriter getWriter() throws IOException {
        if (outputStream != null) {
            throw new IllegalStateException("getOutputStream() 을 이미 호출했습니다.");
        }
        if (writer == null) {
            ServletOutputStream tee = new TeeOutputStream(super.getOutputStream(), buffer);
            writer = new PrintWriter(new OutputStreamWriter(tee, charset()), false);
        }
        return writer;
    }

    /** 우리가 만든 PrintWriter 는 컨테이너가 모르므로, 응답이 끝날 때 필터가 직접 비워 줘야 한다. */
    @Override
    public void flushBuffer() throws IOException {
        if (writer != null) {
            writer.flush();
        }
        super.flushBuffer();
    }

    public void flushWriter() {
        if (writer != null) {
            writer.flush();
        }
    }

    public String capturedBody() {
        return buffer.asString(charset());
    }

    public boolean truncated() {
        return buffer.truncated();
    }

    public long totalBytes() {
        return buffer.total();
    }

    private Charset charset() {
        String encoding = getCharacterEncoding();
        return encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
    }

    private static final class TeeOutputStream extends ServletOutputStream {

        private final ServletOutputStream delegate;
        private final BoundedBuffer buffer;

        TeeOutputStream(ServletOutputStream delegate, BoundedBuffer buffer) {
            this.delegate = delegate;
            this.buffer = buffer;
        }

        @Override
        public void write(int b) throws IOException {
            delegate.write(b);
            buffer.write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            delegate.write(b, off, len);
            buffer.write(b, off, len);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            delegate.setWriteListener(listener);
        }
    }
}
