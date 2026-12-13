package com.viitube.proxy;

import java.util.Map;

/**
 * Escaping XML + bardzo prosty silnik szablonów: podmienia {{token}} na wartości z mapy.
 * Dzięki temu format odpowiedzi (assets/templates/*.xml) da się edytować bez rekompilacji.
 */
public class XmlUtil {

    public static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    /** The text of escaped XML character data (the five entities and numeric references). */
    public static String unescape(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            int end = c == '&' ? s.indexOf(';', i) : -1;
            if (end > i && end - i <= 10) {
                String name = s.substring(i + 1, end);
                String value = null;
                if (name.equals("amp")) value = "&";
                else if (name.equals("lt")) value = "<";
                else if (name.equals("gt")) value = ">";
                else if (name.equals("quot")) value = "\"";
                else if (name.equals("apos")) value = "'";
                else if (name.startsWith("#")) {
                    try {
                        int code = name.startsWith("#x") || name.startsWith("#X")
                                ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
                        value = new String(Character.toChars(code));
                    } catch (RuntimeException e) {
                        value = null;
                    }
                }
                if (value != null) {
                    out.append(value);
                    i = end + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** Podmienia {{key}} na escapowaną wartość - używać dla zwykłego tekstu (tytuły, opisy itp.). */
    public static String render(String template, Map<String, String> vars) {
        String out = template;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("{{" + e.getKey() + "}}", escape(e.getValue()));
        }
        return out;
    }

    /** Jak render(), ale bez escapowania - do wklejania już gotowych fragmentów XML (np. zagnieżdżonych entry). */
    public static String renderRaw(String template, Map<String, String> vars) {
        String out = template;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("{{" + e.getKey() + "}}", e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }
}
