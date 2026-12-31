package com.aadil.novaupdater;

import com.aadil.novaupdater.core.TextComparison;
import org.junit.Test;
import static org.junit.Assert.*;

public class TextComparisonTest {
    private void check(String a, String b, int line, int col, int left, int right, int n, int m) {
        TextComparison.Difference d = TextComparison.compare(a, b);
        assertNotNull(d);
        assertArrayEquals(new int[]{line, col, left, right, n, m},
                new int[]{d.line, d.column, d.left, d.right, d.leftLength, d.rightLength});
    }

    @Test public void identical() {
        assertNull(TextComparison.compare("", ""));
        assertNull(TextComparison.compare("آب\r\n🙂", "آب\r\n🙂"));
    }
    @Test public void emptySide() { check("", "🙂", 1, 1, -1, 0x1f642, 0, 1); }
    @Test public void trailingSpace() { check("ab ", "ab", 1, 3, ' ', -1, 1, 0); }
    @Test public void mixedLines() { check("a\rb\r\nc\nd", "a\rb\r\nc\nD", 4, 1, 'd', 'D', 1, 1); }
    @Test public void exactLineBreaks() { check("a\r\nb", "a\nb", 1, 2, 13, 10, 1, 0); }
    @Test public void sharedSurrogate() { check("🙂😀", "🙂😁", 1, 2, 0x1f600, 0x1f601, 1, 1); }
    @Test public void noNormalization() { check("é", "e\u0301", 1, 1, 233, 'e', 1, 2); }
    @Test public void insertedText() { check("a🙂z", "aب🙂z", 1, 2, 0x1f642, 'ب', 0, 1); }
    @Test public void separatedEdits() { check("cat", "bat!", 1, 1, 'c', 'b', 3, 4); }
    @Test public void inputBoundary() {
        String s = new String(new char[19999]).replace('\0', 'ع');
        check(s + "a", s + "b", 1, 20000, 'a', 'b', 1, 1);
    }
}
