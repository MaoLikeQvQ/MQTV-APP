package com.fongmi.quickjs.utils;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class DrpyParserTest {

    private final DrpyParser parser = new DrpyParser();
    private final String html = "<div class='group'><ul><li><a href='/v/1.html' title='第一集'>第一集 <span>更新</span></a><img data-src='../1.jpg'></li>"
            + "<li><a href='/v/2.html'>第二集</a><img src='/2.jpg'></li></ul></div><div class='group'><ul><li>其他分组</li></ul></div>";

    @Test
    public void hikerIndexesAndArrays() {
        assertEquals("第一集 更新", parser.pdfh(html, ".group&&li&&a&&Text"));
        assertEquals("其他分组", parser.pdfh(html, "li:eq(-1)&&Text"));
        assertEquals("/v/2.html", parser.pdfh(html, "li:eq(1)&&a&&href"));
        assertEquals(2, parser.pdfa(html, ".group&&li").size());
        assertEquals(3, parser.pdfa(html, "li").size());
        assertEquals("第二集", parser.pdfh(parser.pdfa(html, ".group&&li").get(1), "a&&Text"));
    }

    @Test
    public void attributesAndHtml() {
        assertEquals("../1.jpg", parser.pdfh(html, "img&&src||data-src"));
        assertTrue(parser.pdfh(html, "a&&Html").contains("<span>更新</span>"));
        assertTrue(parser.pdfh(html, "a").startsWith("<a href=\"/v/1.html\""));
    }

    @Test
    public void exclusionsDoNotMutateCachedDocuments() {
        assertEquals("第一集", parser.pdfh(html, "a--span&&Text"));
        assertEquals("第一集 更新", parser.pdfh(html, "a&&Text"));
        assertFalse(parser.pdfa(html, "li--img").get(0).contains("<img"));
        assertTrue(parser.pdfa(html, "li").get(0).contains("<img"));
    }

    @Test
    public void textOmitsScriptsAndPreservesWordBoundaries() {
        assertEquals("one two three", parser.pdfh("<p>one</p><p>two<br>three</p><script>hidden()</script>", "body&&Text"));
    }

    @Test
    public void relativeUrlsStylesAndSpecialSchemes() {
        assertEquals("https://example.com/v/1.html", parser.pd(html, "a&&href", "https://example.com/list/"));
        assertEquals("https://example.com/1.jpg", parser.pd(html, "img&&data-src", "https://example.com/list/"));
        assertEquals("https://cdn.example/v.m3u8", parser.pd("<a href='//cdn.example/v.m3u8'>x</a>", "a&&href", "https://example.com/"));
        assertEquals("https://example.com/a.jpg", parser.pd("<i style=\"background:url('/a.jpg')\"></i>", "i&&style", "https://example.com/"));
        assertEquals("magnet:?xt=abc", parser.pd("<a href='magnet:?xt=abc'>x</a>", "a&&href", "https://example.com/"));
        assertEquals("第一集", parser.pd(html, "a&&title", "https://example.com/"));
        assertEquals("https://example.com/detail.html?page=2", parser.pd("<a href='?page=2'>next</a>", "a&&href", "https://example.com/detail.html"));
    }

    @Test
    public void missingValuesAndEmptyInputs() {
        assertEquals("", parser.pdfh(html, ".missing&&Text"));
        assertEquals("", parser.pdfh(html, "a&&missing"));
        assertEquals(List.of(), parser.pdfa(html, ".missing"));
        assertEquals(List.of(), parser.pdfa("", "li"));
        assertEquals("", parser.pdfh(null, "Text"));
        assertEquals("", parser.pdfh(html, ""));
    }

    @Test
    public void batchEpisodesUseRootAnchorsAndKeepCachedPageIntact() {
        assertEquals(List.of("第一集$https://example.com/v/1.html", "第二集$https://example.com/v/2.html"),
                parser.pdfl(html, ".group&&li", "a--span&&Text", "a&&href", "https://example.com/"));
        assertEquals(List.of("第1集$https://example.com/1"), parser.pdfl("<a href='/1'>第1集</a>", "a", "body&&Text", "a&&href", "https://example.com/"));
        assertEquals("第一集 更新", parser.pdfh(html, "a&&Text"));
    }

    @Test
    public void largeSeriesRetainsEveryLineAndEpisode() {
        StringBuilder page = new StringBuilder();
        for (int line = 0; line < 5; line++) {
            page.append("<div class='line'><ul>");
            for (int ep = 1; ep <= 1194; ep++) page.append("<li><a href='/play/").append(line).append('/').append(ep).append("'>第").append(ep).append("集</a></li>");
            page.append("</ul></div>");
        }
        for (int line = 0; line < 5; line++) {
            List<String> episodes = parser.pdfl(page.toString(), ".line:eq(" + line + ")&&li", "Text", "a&&href", "https://example.com/");
            assertEquals(1194, episodes.size());
            assertEquals("第1194集$https://example.com/play/" + line + "/1194", episodes.get(1193));
        }
    }
}
