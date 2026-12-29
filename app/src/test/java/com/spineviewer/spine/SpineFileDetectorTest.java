package com.spineviewer.spine;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class SpineFileDetectorTest {
    @Test public void readsOneBoundedHeaderEvenWithShortReads() throws IOException {
        String json = "{\"skeleton\":{\"spine\":\"4.1.23\"}," + " ".repeat(2048) + "\"bones\":[]}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ByteArrayInputStream input = new ByteArrayInputStream(bytes) {
            @Override public int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(len, 3));
            }
        };
        var result = SpineFileDetector.detectHeader(input, true, true);
        assertEquals(SpineVersion.V4_1, result.detectedVersion);
        assertEquals("4.1.23", result.rawVersionString);
        assertEquals(bytes.length - 512, input.available());
    }

    @Test public void ignoresUnrelatedJsonButKeepsUnversionedSkeletons() throws IOException {
        assertNull(scan("{\"other\":{}}", true));
        var oldJson = scan("{\"bones\":[]}", true);
        assertNotNull(oldJson);
        assertNull(oldJson.detectedVersion);
        assertNotNull(scan("", false));
    }

    @Test public void recognizesBothBinaryHeaders() throws IOException {
        assertEquals(SpineVersion.V3_8, scan("\004abc\0073.8.99", false).detectedVersion);
        assertEquals(SpineVersion.V4_3, scan("abcdefgh\0064.3.1", false).detectedVersion);
    }

    private static SpineFileDetector.DetectionResult scan(String text, boolean json) throws IOException {
        return SpineFileDetector.detectHeader(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), json, true);
    }
}
