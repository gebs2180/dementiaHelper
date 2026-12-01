package com.dementiahelper.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class CsvTest {

    @Test
    void readsQuotesEscapedQuotesCommasAndLineBreaksInsideFields() {
        String text = "﻿name,notes\r\n\"Test Support Group, Columbus\",\"Said \"\"call first\"\"\nsecond line\"\r\nplain,\r\n";
        List<Csv.Row> rows = Csv.parse(text);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).fields()).containsExactly("name", "notes");
        assertThat(rows.get(1).fields()).containsExactly("Test Support Group, Columbus", "Said \"call first\"\nsecond line");
        assertThat(rows.get(1).line()).isEqualTo(2);
        assertThat(rows.get(2).fields()).containsExactly("plain", "");
        assertThat(rows.get(2).line()).isEqualTo(4);
    }

    @Test
    void skipsBlankLinesAndReadsALastLineWithoutABreak() {
        assertThat(Csv.parse("a,b\n\n1,2")).extracting(Csv.Row::fields)
                .containsExactly(List.of("a", "b"), List.of("1", "2"));
    }

    @Test
    void anUnclosedQuoteIsAnError() {
        assertThatThrownBy(() -> Csv.parse("a\n\"never closed\n")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Line 2");
    }
}
