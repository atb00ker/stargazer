package io.github.atb00ker.stargazer;

import org.junit.Test;

import java.nio.ByteBuffer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class CameraPreviewTest {
    @Test public void copiesPackedUnsignedLuma() {
        byte[] expected = {0, 7, (byte) 128, (byte) 255};
        ByteBuffer source = ByteBuffer.wrap(expected);
        byte[] luma = new byte[4];

        CameraPreview.copyLuma(source, luma, 2, 2, 2, 1);

        assertArrayEquals(expected, luma);
        assertEquals(0, source.position());
    }

    @Test public void stripsPaddingWithNoPaddingAfterLastRow() {
        ByteBuffer source = ByteBuffer.wrap(new byte[] {99, 2, 4, 99, 99, 6, 8});
        source.position(1);
        byte[] luma = new byte[4];

        CameraPreview.copyLuma(source, luma, 2, 2, 4, 1);

        assertArrayEquals(new byte[] {2, 4, 6, 8}, luma);
        assertEquals(1, source.position());
    }

    @Test public void stripsPaddingBetweenPixelsAndRows() {
        ByteBuffer source = ByteBuffer.wrap(new byte[] {2, 99, 4, 99, 99, 6, 99, 8});
        byte[] luma = new byte[4];

        CameraPreview.copyLuma(source, luma, 2, 2, 5, 2);

        assertArrayEquals(new byte[] {2, 4, 6, 8}, luma);
    }

    @Test public void prefersLargerCompatibleStreamsAndRejectsUnsupportedSizes() {
        assertEquals(1280, CameraPreview.analysisStreamEdge(1280, 960, 1024, 768));
        assertEquals(960, CameraPreview.analysisStreamEdge(960, 720, 1024, 768));
        assertEquals(640, CameraPreview.analysisStreamEdge(640, 480, 1024, 768));
        assertEquals(0, CameraPreview.analysisStreamEdge(1280, 720, 1024, 768));
        assertEquals(0, CameraPreview.analysisStreamEdge(1440, 1080, 1024, 768));
        assertEquals(0, CameraPreview.analysisStreamEdge(320, 240, 1024, 768));
    }
}
