package io.github.rlagnlfo1004.requestlogging.body;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;

/** 상한까지만 바이트를 모으고, 넘친 양은 세기만 한다. 큰 바디가 들어와도 메모리는 상한만큼만 쓴다. */
final class BoundedBuffer {

    private final int limit;
    private final ByteArrayOutputStream bytes;
    private long total;

    BoundedBuffer(int limit) {
        this.limit = limit;
        this.bytes = new ByteArrayOutputStream(Math.min(limit, 256));
    }

    void write(int b) {
        total++;
        if (bytes.size() < limit) {
            bytes.write(b);
        }
    }

    void write(byte[] b, int off, int len) {
        if (len <= 0) {
            return;
        }
        total += len;
        int room = limit - bytes.size();
        if (room > 0) {
            bytes.write(b, off, Math.min(room, len));
        }
    }

    int size() {
        return bytes.size();
    }

    /** 지금까지 지나간 전체 바이트 수. 버퍼에 담긴 양보다 크면 잘린 것이다. */
    long total() {
        return total;
    }

    boolean truncated() {
        return total > bytes.size();
    }

    String asString(Charset charset) {
        return bytes.toString(charset);
    }
}
