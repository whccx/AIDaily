package com.ruiye.aidaily;

import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.parser.Parser;
import java.util.*;
import java.util.regex.*;
import java.io.IOException;
import java.text.SimpleDateFormat;

final class Sources {
    static final String JUYA="https://daily.juya.uk/rss.xml";
    static final String SITE="https://aibriefs.news";
    static final String BRIEFS=SITE+"/ai-news-today";
    private static String text(Element e) { return e==null?"":e.text().trim(); }
    static String url(Element e, String name) {
        String s=e==null?"":e.absUrl(name);
        return s.startsWith("https://")?s:"";
    }
    static void media(Article a,Element element) {
        for(Element img:element.select("img[src]")) {
            String src=url(img,"src");
            if(!src.isEmpty()&&!a.lines("images").contains(src)) a.append("images",src);
        }
        for(Element v:element.select("video[src], video source[src], a[href]")) {
            String u=url(v,v.hasAttr("href")?"href":"src");
            if(!u.isEmpty() && (!v.hasAttr("href") || u.matches("https://(www\\.)?(youtube\\.com/watch.*|youtu\\.be/.*|bilibili\\.com/video/.*|.*\\.mp4(\\?.*)?)")))
                if(!a.lines("videos").contains(u)) a.append("videos",u);
        }
    }
    static List<Article> juya(String xml) throws IOException {
        Document feed=Jsoup.parse(xml,JUYA,Parser.xmlParser());
        List<Article> result=new ArrayList<>();
        for(Element item:feed.select("item")) {
            String day=text(item.selectFirst("title")), link=text(item.selectFirst("link"));
            if(!day.matches("\\d{4}-\\d{2}-\\d{2}") || !link.startsWith("https://daily.juya.uk/")) continue;
            Element encoded=item.getElementsByTag("content:encoded").first();
            if(encoded==null) continue;
            Document doc=Jsoup.parse(encoded.wholeText(),link);
            String bili=url(doc.selectFirst("a[href*=bilibili.com/video]"),"href");
            String tube=url(doc.selectFirst("a[href*=youtube.com/watch]"),"href");
            String section="";
            for(Element h:doc.select("h2,h3")) {
                if(h.normalName().equals("h2")) { section=h.text();continue; }
                if(section.equals("概览") || !h.hasAttr("id")) continue;
                Element title=h.selectFirst("a");
                String name=title==null?h.text().replaceFirst("\\s*#\\d+$",""):title.text();
                Article a=new Article().set("cn",name).set("issue",link+"#"+h.id())
                        .set("jd",day).set("section",section).set("original",url(title,"href"))
                        .set("bili",bili).set("tube",tube);
                media(a,h);
                for(Element p=h.nextElementSibling();p!=null;p=p.nextElementSibling()) {
                    String tag=p.normalName();
                    if(tag.matches("hr|h[1-3]")) break;
                    String value=p.text().trim();
                    if(tag.equals("blockquote")) a.set("summary",value);
                    else if(tag.equals("p") && !value.startsWith("相关链接")) a.append("body",value);
                    media(a,p);
                }
                if(!a.has("summary") && a.has("body")) a.set("summary",a.lines("body").get(0));
                if(!name.isEmpty() && (a.has("summary")||a.has("original"))) result.add(a);
            }
        }
        if(result.isEmpty()) throw new IOException("中文来源未解析到文章");
        return result;
    }
    private static String topic(String s) {
        return switch(s) {
            case "AI Models" -> "大模型"; case "AI Agents" -> "智能体";
            case "Policy" -> "政策与安全"; case "Business" -> "商业";
            case "Launch" -> "新品发布"; case "Analysis" -> "分析";
            case "Event" -> "动态"; case "Research" -> "研究";
            case "AI Tools" -> "工具"; case "Infrastructure" -> "基础设施";
            default -> s;
        };
    }
    static List<Article> briefs(String html) throws Exception {
        Document doc=Jsoup.parse(html,BRIEFS);
        Element header=doc.selectFirst("main h1");
        if(header==null) throw new IOException("英文来源 缺少日期");
        String raw=text(header);
        if(!raw.matches(".*[0-9]{4}.*")) raw=text(header.nextElementSibling());
        SimpleDateFormat format=new SimpleDateFormat("EEEE, MMMM d, yyyy",Locale.US);
        format.setLenient(false);
        String day=new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(format.parse(raw));
        Map<String,Article> items=new LinkedHashMap<>();
        for(Element e:doc.select("main article, main li")) {
            Element heading=e.selectFirst("h2 a[href^=/card/]");
            boolean top=heading!=null;
            if(!top) heading=e.selectFirst("a[href^=/card/]");
            String link=url(heading,"href");
            if(!link.startsWith(SITE+"/card/") || text(heading).isEmpty()) continue;
            List<String> tags=e.select("span:not([aria-hidden])").eachText();
            String type=tags.isEmpty()?"快讯":tags.get(top && tags.size()>1?1:0);
            Article a=new Article().set("en",heading.text()).set("ad",day).set("brief",link)
                    .set("topic",topic(type)).set("abstract",text(e.selectFirst("p")));
            if(top) a.set("lead","1");
            for(String t:tags) if(t.matches("[0-9]+ sources?")) a.set("count",t.split(" ")[0]);
            media(a,e);
            items.putIfAbsent(link,a);
        }
        if(items.isEmpty()) throw new IOException("英文来源 未解析到文章");
        return new ArrayList<>(items.values());
    }
    static void detail(Article a,String html) {
        Element main=Jsoup.parse(html,a.get("brief")).selectFirst("main");
        if(main==null) return;
        for(Element child:main.children()) {
            if(child.normalName().equals("p")) a.append("abstract",child.text());
        }
        Element type=main.selectFirst("a[href^=/topic/]");
        if(type!=null) a.set("topic",topic(type.text()));
        if(!a.has("abstract") && main.selectFirst("h1")!=null)
            a.set("abstract","本站未提供摘要，可在下方查看原始出处。");
        a.set("originAB",url(main.selectFirst("a[href^=https://]"),"href"));
        for(Element child:main.children()) if(child.normalName().equals("img")) media(a,child);
    }
}
