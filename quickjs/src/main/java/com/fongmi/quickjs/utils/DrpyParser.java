package com.fongmi.quickjs.utils;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hiker selectors used by TVBox drpy rules. Owned by one Spider executor. */
public final class DrpyParser {

    private static final Pattern NO_INDEX = Pattern.compile(":eq|:lt|:gt|:first|:last|:not|:even|:odd|:has|:contains|:matches|:empty|^body$|^#");
    private static final Pattern EQ = Pattern.compile(":eq\\((-?\\d+)\\)");
    private static final Pattern URL_ATTR = Pattern.compile("(url|src|href|-original|-src|-play|-url|style)$|^(data-|url-|src-)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPECIAL_URL = Pattern.compile("^(ftp|magnet|thunder|ws):", Pattern.CASE_INSENSITIVE);
    private static final Pattern STYLE_URL = Pattern.compile("url\\(\\s*(['\"]?)(.*?)\\1\\s*\\)", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final String[] sources = new String[2];
    private final Document[] documents = new Document[2];

    private Document document(String html, boolean first) {
        int index = first ? 0 : 1;
        if (!html.equals(sources[index])) {
            sources[index] = html;
            documents[index] = html.equals(sources[1 - index]) ? documents[1 - index] : Jsoup.parse(html);
            documents[index].outputSettings().prettyPrint(false);
        }
        return documents[index];
    }

    private Elements select(Element root, String rule, boolean first) {
        Elements nodes = new Elements(root);
        String[] parts = rule.split("&&");
        for (int i = 0; i < parts.length; i++) {
            String[] selectors = parts[i].trim().split("--");
            String selector = selectors[0].trim();
            Matcher eq = EQ.matcher(selector);
            if (eq.find()) {
                nodes = nodes.select(selector.substring(0, eq.start()));
                int index = Integer.parseInt(eq.group(1));
                nodes = nodes.eq(index < 0 ? nodes.size() + index : index);
                String rest = selector.substring(eq.end()).trim();
                if (!rest.isEmpty()) nodes = nodes.select(rest);
            } else {
                nodes = nodes.select(selector);
                String[] words = selector.split("\\s+");
                if ((first || i < parts.length - 1) && !NO_INDEX.matcher(words[words.length - 1]).find()) nodes = nodes.eq(0);
            }
            if (nodes.isEmpty()) return nodes;
            if (selectors.length > 1) {
                nodes = nodes.clone();
                for (int j = 1; j < selectors.length; j++) nodes.select(selectors[j]).remove();
            }
        }
        return nodes;
    }

    public String pdfh(String html, String rule) {
        return pd(html, rule, "");
    }

    public String pd(String html, String rule, String base) {
        if (html == null || html.isEmpty() || rule == null || rule.isBlank()) return "";
        return extract(document(html, true), rule, base == null ? "" : base);
    }

    private String extract(Element root, String rule, String base) {
        if (rule == null || rule.isBlank()) return "";
        if (rule.equals("Text") || rule.equals("body&&Text")) return root.text();
        if (rule.equals("Html") || rule.equals("body&&Html")) return root.outerHtml();
        int split = rule.lastIndexOf("&&");
        String option = split < 0 ? "" : rule.substring(split + 2).trim();
        Elements nodes = select(root, split < 0 ? rule : rule.substring(0, split), true);
        if (option.isEmpty()) return nodes.outerHtml();
        if (option.equals("Text")) return nodes.text();
        if (option.equals("Html")) return nodes.html();
        for (String attr : option.split("\\|\\|?")) {
            String value = nodes.attr(attr);
            if (attr.toLowerCase(java.util.Locale.ROOT).contains("style")) {
                Matcher match = STYLE_URL.matcher(value);
                if (match.find()) value = match.group(2);
            }
            if (value.isEmpty()) continue;
            if (!base.isEmpty() && URL_ATTR.matcher(attr).find() && !SPECIAL_URL.matcher(value).find()) {
                if (value.contains("http")) value = value.substring(value.indexOf("http"));
                else {
                    Element link = new Element("a");
                    link.setBaseUri(base);
                    value = link.attr("href", value).absUrl("href");
                }
            }
            return value;
        }
        return "";
    }

    public List<String> pdfa(String html, String rule) {
        List<String> items = new ArrayList<>();
        if (html == null || html.isEmpty() || rule == null || rule.isBlank()) return items;
        for (Element node : select(document(html, false), rule, false)) items.add(node.outerHtml());
        return items;
    }

    public List<String> pdfl(String html, String rule, String texts, String urls, String base) {
        List<String> items = new ArrayList<>();
        if (html == null || html.isEmpty() || rule == null || rule.isBlank()) return items;
        for (Element node : select(document(html, false), rule, false)) {
            items.add(extract(node, texts, "").trim() + "$" + extract(node, urls, base == null ? "" : base));
        }
        return items;
    }
}
