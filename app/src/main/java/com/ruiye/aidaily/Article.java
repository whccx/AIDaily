package com.ruiye.aidaily;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** One event may have independent publication dates, sources and media. */
final class Article {
    private final JSONObject data;
    Article() { data = new JSONObject(); }
    Article(String value) throws JSONException { data = new JSONObject(value); }
    String json() { return data.toString(); }
    private static final java.util.regex.Pattern CREDIT=java.util.regex.Pattern.compile(
            "(?i)(?:橘鸦(?:\\s*AI\\s*早报)?|AI\\s*Briefs(?:[.]news)?)");
    String get(String key) {
        String value=data.optString(key,"");
        return switch(key) {
            case "cn","en","summary","body","abstract","topic","section" -> CREDIT.matcher(value).replaceAll("").trim();
            default -> value;
        };
    }
    boolean has(String key) { return !get(key).isEmpty(); }
    Article set(String key, String value) {
        try { if (value!=null && !value.isEmpty()) data.put(key,value); }
        catch (JSONException e) { throw new IllegalArgumentException(e); }
        return this;
    }
    void append(String key, String value) {
        if (value.isEmpty()) return;
        set(key, has(key)?get(key)+"\n"+value:value);
    }
    List<String> lines(String key) {
        return has(key)?Arrays.asList(get(key).split("\n")):Collections.emptyList();
    }
    Article copy() {
        try { return new Article(json()); } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    String title() { return has("cn")?get("cn"):get("en"); }
    String date() { return get("jd").compareTo(get("ad"))>0?get("jd"):get("ad"); }
    String link() { return has("brief")?get("brief"):get("issue"); }
    String intro() { return has("summary")?get("summary"):get("abstract"); }
    boolean paired() { return has("issue") && has("brief"); }
    String source() { return paired()?"综合报道":has("brief")?"英文来源":"中文来源"; }
    String category() {
        if (has("topic")) return get("topic");
        return has("section")?get("section"):"快讯";
    }
    boolean matches(String query) {
        return (title()+" "+get("en")+" "+category()+" "+source()+" "+get("section")+" "+
                get("summary")+" "+get("body")+" "+get("abstract")).toLowerCase(Locale.ROOT)
                .contains(query.trim().toLowerCase(Locale.ROOT));
    }
    boolean isSaved(SharedPreferences prefs) {
        return prefs.contains(link()) || (has("issue") && prefs.contains(get("issue")));
    }
    boolean toggle(SharedPreferences prefs) {
        if (isSaved(prefs)) {
            prefs.edit().remove(link()).remove(get("issue")).apply();
            return false;
        }
        prefs.edit().putString(link(),json()).apply();
        return true;
    }
    static List<Article> saved(SharedPreferences prefs) {
        ArrayList<Article> list=new ArrayList<>();
        for (Object value : prefs.getAll().values()) {
            try { list.add(new Article((String)value)); } catch (JSONException ignored) {}
        }
        list.sort(Comparator.comparing(Article::date).reversed().thenComparing(Article::title));
        return list;
    }
}
