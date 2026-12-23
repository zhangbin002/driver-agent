package driveragent.governance;

import java.util.Arrays;
import java.util.stream.IntStream;

final class SourceLocation {
    private final String path;
    private final int[] lineStarts;

    SourceLocation(String path, String text) {
        this.path = path;
        lineStarts = IntStream.concat(IntStream.of(0), IntStream.range(0, text.length())
            .filter(offset -> text.charAt(offset) == '\n').map(offset -> offset + 1)).toArray();
    }

    int line(int offset) {
        int index = Arrays.binarySearch(lineStarts, offset);
        return index >= 0 ? index + 1 : -index - 1;
    }

    String at(int offset) {
        return path + ":" + line(offset);
    }
}
