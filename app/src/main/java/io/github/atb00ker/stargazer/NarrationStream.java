package io.github.atb00ker.stargazer;

import android.media.MediaDataSource;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Provides Android's Ogg extractor with a file size and random access over HTTPS. */
final class NarrationStream extends MediaDataSource {
    private static final int BUFFER_SIZE = 128 * 1024;
    private static final int TIMEOUT_MILLIS = 5000;
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");

    private final URL url;
    private final byte[] buffer = new byte[BUFFER_SIZE];
    private long length = -1;
    private long start = -1;
    private int count;
    private volatile HttpURLConnection active;
    private volatile boolean closed;

    NarrationStream(URL url) {
        this.url = url;
    }

    @Override public synchronized long getSize() throws IOException {
        if (length < 0) load(0);
        return length;
    }

    @Override public synchronized int readAt(long position, byte[] output, int offset, int size) throws IOException {
        if (closed) throw new IOException("Narration closed");
        if (size == 0) return 0;
        if (position < 0 || position >= getSize()) return -1;
        if (position < start || position >= start + count) {
            load(position - position % BUFFER_SIZE);
        }
        int index = (int) (position - start);
        int available = Math.min(size, count - index);
        System.arraycopy(buffer, index, output, offset, available);
        return available;
    }

    private void load(long position) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        active = connection;
        try {
            if (closed) throw new IOException("Narration closed");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("Range", "bytes=" + position + "-" + (position + BUFFER_SIZE - 1));
            if (connection.getResponseCode() != HttpURLConnection.HTTP_PARTIAL) {
                throw new IOException("Narration range unavailable");
            }
            String header = connection.getHeaderField("Content-Range");
            Matcher range = RANGE.matcher(header != null ? header : "");
            if (!range.matches()) throw new IOException("Invalid narration range");
            long first = Long.parseLong(range.group(1));
            long last = Long.parseLong(range.group(2));
            long total = Long.parseLong(range.group(3));
            if (first != position || last < first || last != Math.min(total - 1, position + BUFFER_SIZE - 1)
                    || (length >= 0 && total != length)) {
                throw new IOException("Unexpected narration range");
            }
            int replySize = (int) (last - first + 1);
            count = 0;
            try (InputStream input = connection.getInputStream()) {
                int received = 0;
                while (received < replySize) {
                    int read = input.read(buffer, received, replySize - received);
                    if (read < 0) throw new EOFException("Incomplete narration range");
                    received += read;
                }
            }
            start = first;
            count = replySize;
            length = total;
        } catch (NumberFormatException error) {
            throw new IOException("Invalid narration length", error);
        } finally {
            active = null;
            connection.disconnect();
        }
    }

    @Override public void close() {
        closed = true;
        HttpURLConnection connection = active;
        if (connection != null) connection.disconnect();
    }
}
