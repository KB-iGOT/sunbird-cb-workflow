package org.sunbird.workflow.utils;


import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class Base64UtilTest {

    /**
     * Tests that the decode method throws an IllegalArgumentException when given input with incorrect padding.
     * This tests the explicitly handled edge case in the method's implementation where incorrect padding is detected.
     */
    @Test
    void testDecodeWithIncorrectPadding() {
        String inputWithIncorrectPadding = "SGVsbG8gV29ybGQ====="; // Extra padding

        assertThrows(IllegalArgumentException.class, () -> {
            Base64Util.decode(inputWithIncorrectPadding, Base64Util.DEFAULT);
        });
    }

    /**
     * Tests that decode throws IllegalArgumentException when input contains incorrect padding.
     */
    @Test
    void testDecodeWithIncorrectPadding_2() {
        byte[] input = "Invalid==Padding".getBytes();

        assertThrows(IllegalArgumentException.class, () -> {
            Base64Util.decode(input, Base64Util.DEFAULT);
        });
    }

    /**
     * Tests that the encode method handles an empty input byte array correctly.
     * This is an edge case where the input is valid but contains no data.
     */
    @Test
    void testEncodeEmptyInput() {
        byte[] emptyInput = new byte[0];
        byte[] result = Base64Util.encode(emptyInput, Base64Util.DEFAULT);
        assertNotNull(result);
        assertEquals(0, result.length);
    }


    /**
     * Tests encoding with padding, non-multiple of 3 input length, and newline insertion.
     *
     * Path constraints:
     * - encoder.do_padding is true
     * - len % 3 > 0
     * - encoder.do_newline && len > 0
     */
    @Test
    void testEncodeWithPaddingAndNewline() {
        byte[] input = "Hello, World!".getBytes();
        int offset = 0;
        int len = input.length;
        int flags = Base64Util.DEFAULT;

        byte[] result = Base64Util.encode(input, offset, len, flags);

        String expected = "SGVsbG8sIFdvcmxkIQ==\n";
        assertEquals(expected, new String(result));
    }

    /**
     * Test encoding with zero-length input.
     * This tests the edge case of providing an empty byte array as input.
     */
    @Test
    void testEncodeWithZeroLengthInput() {
        byte[] input = new byte[0];
        byte[] result = Base64Util.encode(input, Base64Util.DEFAULT);
        assertNotNull(result);
        assertEquals(0, result.length);
    }

    /**
     * Tests the decode method with a simple Base64 encoded string.
     * This test verifies that the method correctly decodes a standard Base64 string
     * using the default flags.
     */
    @Test
    void test_decode_1() {
        String input = "SGVsbG8gV29ybGQ=";
        byte[] expected = "Hello World".getBytes();
        byte[] result = Base64Util.decode(input, Base64Util.DEFAULT);
        assertArrayEquals(expected, result);
    }

    /**
     * Test case for decoding a simple Base64 encoded string
     * This test verifies that the decode method correctly decodes a Base64 encoded input
     * using the default flags (Base64Util.DEFAULT)
     */
    @Test
    void test_decode_1_2() {
        String input = "SGVsbG8gV29ybGQ="; // "Hello World" in Base64
        byte[] expectedOutput = "Hello World".getBytes();
        byte[] result = Base64Util.decode(input.getBytes(), Base64Util.DEFAULT);
        assertArrayEquals(expectedOutput, result);
    }

    /**
     * Test case for decoding an empty input array.
     * This test verifies that the decode method correctly handles an empty input
     * and returns an empty byte array without throwing an exception.
     */
    @Test
    void test_decode_emptyInput() {
        byte[] input = new byte[0];
        byte[] result = Base64Util.decode(input, 0, 0, Base64Util.DEFAULT);
        assertArrayEquals(new byte[0], result);
    }

    /**
     * Test case for decoding a Base64 input that results in an output of exact length.
     * This test verifies that the decode method correctly processes the input and
     * returns the output array without needing to create a new array.
     */
    @Test
    void test_decode_exactOutputLength() {
        // Input that will decode to an exact length output
        byte[] input = "SGVsbG8gV29ybGQ=".getBytes();
        int offset = 0;
        int len = input.length;
        int flags = Base64Util.DEFAULT;

        byte[] result = Base64Util.decode(input, offset, len, flags);

        // Expected output: "Hello World"
        byte[] expected = {72, 101, 108, 108, 111, 32, 87, 111, 114, 108, 100};
        assertArrayEquals(expected, result);
    }


    /**
     * Tests the encode method with no padding and newline insertion.
     * This test case covers the path where padding is disabled (!encoder.do_padding)
     * and newline insertion is enabled (encoder.do_newline && len > 0).
     */
    @Test
    void test_encode_3() {
        byte[] input = "Hello, World!".getBytes();
        int offset = 0;
        int len = input.length;
        int flags = Base64Util.NO_PADDING | Base64Util.CRLF;

        byte[] result = Base64Util.encode(input, offset, len, flags);

        String expected = "SGVsbG8sIFdvcmxkIQ==\r\n".replace("==", "");
        String actual = new String(result);

        assertEquals(expected, actual);
    }

    /**
     * Testcase 4 for public static byte[] encode(byte[] input, int offset, int len, int flags)
     * Tests encoding with padding when input length is not a multiple of 3 and newlines are disabled.
     */
    @Test
    void test_encode_4() {
        byte[] input = {1, 2, 3, 4, 5};
        int offset = 0;
        int len = 5;
        int flags = Base64Util.NO_WRAP; // Disable newlines

        byte[] result = Base64Util.encode(input, offset, len, flags);

        // Expected output: "AQIDBAU=" (Base64 encoded with padding)
        byte[] expected = {65, 81, 73, 68, 66, 65, 85, 61};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncodeToString_validInput() {
        byte[] input = "hello world".getBytes(StandardCharsets.UTF_8);

        String encoded = Base64Util.encodeToString(input, 0, input.length, 0);

        assertEquals("aGVsbG8gd29ybGQ=\n", encoded);
    }

    @Test
    void testEncodeToString_partialInput() {
        byte[] input = "hello world".getBytes(StandardCharsets.UTF_8);

        String encoded = Base64Util.encodeToString(input, 6, 5, 0);

        assertEquals("d29ybGQ=\n", encoded);  // "world"
    }

    @Test
    void testEncodeToString_withEmptyArray() {
        byte[] input = new byte[0];

        String encoded = Base64Util.encodeToString(input, 0, 0, 0);

        assertEquals("", encoded);
    }

    /**
     * Covers the "exact multiple of 3 bytes, newlines enabled, no leftover bytes" branch:
     * a trailing newline is appended with no padding characters.
     */
    @Test
    void testEncodeWithDefaultFlags_exactMultipleOfThreeBytes_appendsTrailingNewlineWithoutPadding() {
        byte[] input = {1, 2, 3, 4, 5, 6};
        byte[] result = Base64Util.encode(input, Base64Util.DEFAULT);

        String actual = new String(result);
        assertFalse(actual.contains("="), "no padding expected for an exact multiple of 3 bytes");
        assertTrue(actual.endsWith("\n"), "a trailing newline is still expected");
    }

    /**
     * Covers the tail-carry-over branches in the Encoder (tailLen == 1 and tailLen == 2 at the
     * top of process()), which a single-shot Base64Util.encode() call never reaches since it
     * always invokes process() exactly once with finish=true. Feeding the input one byte at a
     * time across repeated process() calls forces bytes to be buffered in Encoder.tail and
     * carried into the next call, exactly like real streaming usage would.
     */
    @Test
    void testEncoderProcess_streamedOneByteAtATime_matchesSingleShotEncode() {
        byte[] input = "Hello, World!".getBytes(StandardCharsets.UTF_8); // 13 bytes, 13 % 3 == 1
        String expected = new String(Base64Util.encode(input, Base64Util.NO_WRAP));

        Base64Util.Encoder encoder = new Base64Util.Encoder(Base64Util.NO_WRAP, new byte[32]);
        StringBuilder actual = new StringBuilder();
        for (int i = 0; i < input.length; i++) {
            encoder.process(input, i, 1, false);
            actual.append(new String(encoder.output, 0, encoder.op));
        }
        encoder.process(input, input.length, 0, true);
        actual.append(new String(encoder.output, 0, encoder.op));

        assertEquals(expected, actual.toString());
    }

    /**
     * Covers the tailLen == 1 success path at the top of process() (a 1-byte tail completed by
     * >= 2 new bytes arriving in the same call), which requires a specific multi-call feed shape:
     * one byte, then several more in a single later call. A one-byte-at-a-time feed never
     * provides 2 new bytes in the same call, so it cannot reach this branch.
     */
    @Test
    void testEncoderProcess_oneByteThenRestInOneChunk_matchesSingleShotEncode() {
        byte[] input = "Hello, World!".getBytes(StandardCharsets.UTF_8);
        String expected = new String(Base64Util.encode(input, Base64Util.NO_WRAP));

        Base64Util.Encoder encoder = new Base64Util.Encoder(Base64Util.NO_WRAP, new byte[32]);
        StringBuilder actual = new StringBuilder();
        encoder.process(input, 0, 1, false);
        actual.append(new String(encoder.output, 0, encoder.op));
        encoder.process(input, 1, input.length - 1, true);
        actual.append(new String(encoder.output, 0, encoder.op));

        assertEquals(expected, actual.toString());
    }

    /**
     * Covers the mid-stream line-wrap branch (a '\n' is inserted and the line-group counter reset
     * partway through encoding, not just at the very end), which only fires once more than
     * LINE_GROUPS (19) groups of 3 bytes - i.e. more than 57 bytes - are encoded in one call.
     */
    @Test
    void testEncodeWithDefaultFlags_longInput_wrapsMidStream() {
        byte[] input = new byte[70];
        for (int i = 0; i < input.length; i++) {
            input[i] = (byte) (i + 1);
        }

        byte[] result = Base64Util.encode(input, Base64Util.DEFAULT);
        String actual = new String(result);

        long newlineCount = actual.chars().filter(c -> c == '\n').count();
        assertEquals(2, newlineCount, "expect one mid-stream line-wrap newline plus the trailing newline");
    }

    /**
     * Covers completing a streamed 2-byte tail that lands exactly on the LINE_GROUPS (19th) group
     * boundary, so finishing that tail group itself must insert the mid-stream line-wrap newline -
     * a combination only reachable by leaving a 2-byte leftover (saveLeftoverBytes' len-2 branch)
     * from a first chunk whose group count is one short of wrapping, then completing it in a second
     * streamed chunk.
     */
    @Test
    void testEncoderProcess_tailCompletionLandsOnLineWrapBoundary_matchesSingleShotEncode() {
        byte[] input = new byte[66];
        for (int i = 0; i < input.length; i++) {
            input[i] = (byte) (i + 1);
        }
        String expected = new String(Base64Util.encode(input, Base64Util.DEFAULT));

        Base64Util.Encoder encoder = new Base64Util.Encoder(Base64Util.DEFAULT, new byte[128]);
        StringBuilder actual = new StringBuilder();
        encoder.process(input, 0, 56, false);
        actual.append(new String(encoder.output, 0, encoder.op));
        encoder.process(input, 56, 10, true);
        actual.append(new String(encoder.output, 0, encoder.op));

        assertEquals(expected, actual.toString());
    }

    /**
     * Same mid-stream line-wrap scenario as {@link #testEncodeWithDefaultFlags_longInput_wrapsMidStream()},
     * but with the CRLF flag set, so the "insert '\r' before '\n'" branch (doCr == true) is exercised
     * in the main full-groups loop, not just the DEFAULT (LF-only) path.
     */
    @Test
    void testEncodeWithCrlfFlag_longInput_wrapsMidStreamWithCarriageReturn() {
        byte[] input = new byte[70];
        for (int i = 0; i < input.length; i++) {
            input[i] = (byte) (i + 1);
        }

        byte[] result = Base64Util.encode(input, Base64Util.DEFAULT | Base64Util.CRLF);
        String actual = new String(result);

        long crlfCount = countOccurrences(actual, "\r\n");
        assertEquals(2, crlfCount, "expect one mid-stream CRLF line-wrap plus the trailing CRLF");
        assertFalse(actual.replace("\r\n", "").contains("\n"), "no bare LF should remain once CRLF is requested");
    }

    /**
     * Same tail-completion-on-line-wrap-boundary scenario as
     * {@link #testEncoderProcess_tailCompletionLandsOnLineWrapBoundary_matchesSingleShotEncode()},
     * but with the CRLF flag set, so the "insert '\r' before '\n'" branch (doCr == true) is exercised
     * inside completePendingTailGroup/encodeTwoLeftoverBytes/appendTrailingNewline too.
     */
    @Test
    void testEncoderProcess_tailCompletionLandsOnLineWrapBoundaryWithCrlf_matchesSingleShotEncode() {
        byte[] input = new byte[66];
        for (int i = 0; i < input.length; i++) {
            input[i] = (byte) (i + 1);
        }
        int flags = Base64Util.DEFAULT | Base64Util.CRLF;
        String expected = new String(Base64Util.encode(input, flags));

        Base64Util.Encoder encoder = new Base64Util.Encoder(flags, new byte[128]);
        StringBuilder actual = new StringBuilder();
        encoder.process(input, 0, 56, false);
        actual.append(new String(encoder.output, 0, encoder.op));
        encoder.process(input, 56, 10, true);
        actual.append(new String(encoder.output, 0, encoder.op));

        assertEquals(expected, actual.toString());
        assertTrue(actual.toString().contains("\r\n"), "expect at least one CRLF line separator");
    }

    private static long countOccurrences(String haystack, String needle) {
        long count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) != -1) {
            count++;
            index += needle.length();
        }
        return count;
    }

}
