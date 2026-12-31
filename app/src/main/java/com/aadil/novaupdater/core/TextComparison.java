package com.aadil.novaupdater.core;

/** Compares bounded editor drafts without normalization or a quadratic diff table.
 * Positions are one-based Unicode code points, not visual glyphs. */
public final class TextComparison {
    private TextComparison() {}

    public static final class Difference {
        public final int line, column, left, right, leftLength, rightLength;

        private Difference(int line, int column, int left, int right, int leftLength, int rightLength) {
            this.line = line;
            this.column = column;
            this.left = left;
            this.right = right;
            this.leftLength = leftLength;
            this.rightLength = rightLength;
        }
    }

    private static int at(String s, int i) {
        return i == s.length() ? -1 : s.codePointAt(i);
    }

    /** Null means exact equality. The span includes unchanged text between separate edits. */
    public static Difference compare(String a, String b) {
        int start = 0, line = 1, column = 1, previous = -1;
        while (start < a.length() && start < b.length()) {
            int cp = a.codePointAt(start);
            if (cp != b.codePointAt(start)) break;
            if (cp == '\r' || cp == '\n') {
                if (cp != '\n' || previous != '\r') line++;
                column = 1;
            } else {
                column++;
            }
            previous = cp;
            start += Character.charCount(cp);
        }
        int endA = a.length(), endB = b.length();
        if (start == endA && start == endB) return null;
        while (endA > start && endB > start) {
            int cp = a.codePointBefore(endA);
            if (cp != b.codePointBefore(endB)) break;
            endA -= Character.charCount(cp);
            endB -= Character.charCount(cp);
        }
        return new Difference(line, column, at(a, start), at(b, start),
                a.codePointCount(start, endA), b.codePointCount(start, endB));
    }
}
