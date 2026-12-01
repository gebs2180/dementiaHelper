package com.dementiahelper.ingest;

import java.util.ArrayList;
import java.util.List;

/**
 * A small RFC 4180 reader: comma separated, fields optionally in double quotes, {@code ""} for a quote inside one,
 * line breaks (LF or CRLF) allowed inside quotes. Enough for the seed list; no dependency for one file.
 */
final class Csv {

    /** One record, with the file line it starts on (1 is the header). */
    record Row(int line, List<String> fields) {
    }

    private Csv() {
    }

    /** Every record in the text, the header included. Throws IllegalArgumentException for an unclosed quote. */
    static List<Row> parse(String text) {
        List<Row> rows = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return rows;
        }
        String s = text.charAt(0) == '﻿' ? text.substring(1) : text;
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean any = false;
        int line = 1;
        int rowStart = 1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    field.append(c);
                }
                continue;
            }
            switch (c) {
                case '"' -> {
                    quoted = true;
                    any = true;
                }
                case ',' -> {
                    fields.add(field.toString());
                    field.setLength(0);
                    any = true;
                }
                case '\r' -> {
                    // part of CRLF; a lone CR is ignored
                }
                case '\n' -> {
                    if (any || !field.isEmpty()) {
                        fields.add(field.toString());
                        rows.add(new Row(rowStart, List.copyOf(fields)));
                    }
                    fields.clear();
                    field.setLength(0);
                    any = false;
                    line++;
                    rowStart = line;
                }
                default -> {
                    field.append(c);
                    any = true;
                }
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Line " + rowStart + ": a quoted field is never closed");
        }
        if (any || !field.isEmpty()) {
            fields.add(field.toString());
            rows.add(new Row(rowStart, List.copyOf(fields)));
        }
        return rows;
    }
}
