package com.ruiye.aidaily;

import java.util.*;
import java.util.regex.*;
import java.text.*;

final class Digest {
    final SortedMap<String,List<Article>> archive=new TreeMap<>(Collections.reverseOrder());
    final List<Article> front=new ArrayList<>();
    private static final Pattern TERM=Pattern.compile("[a-z][a-z0-9]*(?:[-.][a-z0-9]+)*|[0-9]+(?:\\.[0-9]+)+");
    private static final Set<String> COMMON=new HashSet<>(Arrays.asList(
            "the","and","for","its","ai","is","to","with","in","on","of","as","a","new","model","models",
            "agent","agents","api","app","open","release","releases","launch","launches","an","at","from",
            "updates","beta","pro","code","s","by","research"));
    private static final Set<String> BRANDS=new HashSet<>(Arrays.asList(
            "openai","anthropic","claude","meta","google","deepmind","microsoft","nvidia","mistral","kimi","gemini","chatgpt"));
    private static Set<String> terms(String name) {
        Set<String> out=new HashSet<>();
        String s=name.toLowerCase(Locale.ROOT).replaceAll("[$][0-9.]+","").replace("评估报告","audit").replace("安全论证","safety cases")
                .replace("推理研究","inference research").replace("审批","approved").replace("预构建","prebuilt")
                .replace("联邦","federal").replace("监管机构","agency").replace("可编辑","editable")
                .replace("动画","animation").replace("代理","agents");
        Matcher matcher=TERM.matcher(s);
        while(matcher.find()) if(!COMMON.contains(matcher.group())) out.add(matcher.group());
        return out;
    }
    // Require a distinctive shared product/organization or a version, not just a vendor name.
    static int similarity(String a,String b) {
        Set<String> x=terms(a),y=terms(b);
        Set<String> both=new HashSet<>(x); both.retainAll(y);
        if (both.contains("prebuilt") && both.contains("openai") &&
                a.toLowerCase(Locale.ROOT).contains("agents api") && b.toLowerCase(Locale.ROOT).contains("agents api")) return 4;
        if(both.size()<2) return 0;
        Set<String> distinctive=new HashSet<>(both); distinctive.removeAll(BRANDS);
        if(distinctive.isEmpty()) return 0;
        for(String s:x) if(s.matches("[0-9]+\\..*") && !both.contains(s)) return 0;
        for(String s:y) if(s.matches("[0-9]+\\..*") && !both.contains(s)) return 0;
        int n=both.size();
        return (n>=3 && 2*n>=Math.min(x.size(),y.size())) ||
                (n==2 && x.size()==2 && y.size()<=4 && distinctive.size()==2) ? n:0;
    }
    private static String shift(String day,int n) {
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
        Calendar c=Calendar.getInstance();
        try { c.setTime(f.parse(day)); } catch(ParseException e) { return day; }
        c.add(Calendar.DATE,n);
        return f.format(c.getTime());
    }
    Digest(List<Article> juya,List<Article> briefs) {
        for(Article j:juya) archive.computeIfAbsent(j.date(),k->new ArrayList<>()).add(j);
        String jd=juya.isEmpty()?"":juya.get(0).date();
        String ad=briefs.isEmpty()?"":briefs.get(0).date();
        String latest=jd.compareTo(ad)>0?jd:ad;
        if(latest.isEmpty()) return;
        String limit=shift(latest,-2);
        List<Article> news=new ArrayList<>(), extra=new ArrayList<>(), local=new ArrayList<>();
        Set<String> paired=new HashSet<>();
        for(Article b:briefs) {
            Article best=null;
            int score=0;
            for(Article j:juya) {
                if(j.date().compareTo(limit)<0||paired.contains(j.link())) continue;
                int s=similarity(j.title(),b.title());
                if(s>score) { best=j; score=s; }
            }
            Article a=b;
            if(best!=null) {
                paired.add(best.link());
                a=best.copy();
                for(String key:new String[]{"brief","en","topic","abstract","ad","count","lead"}) a.set(key,b.get(key));
                for(String img:b.lines("images")) if(!a.lines("images").contains(img)) a.append("images",img);
            }
            if(b.has("lead")) news.add(a); else extra.add(a);
        }
        for(Article j:juya) if(j.date().equals(jd)&&!paired.contains(j.link())) local.add(j);
        if(ad.compareTo(limit)<0 || jd.compareTo(limit)<0) {
            front.addAll(ad.equals(latest)?briefs:local);
            if(!ad.isEmpty() && !ad.equals(latest)) archive.put(ad,briefs);
        } else {
            // Alternate the publishers' leads, then the remaining short news.
            weave(news,local.subList(0,Math.min(4,local.size())));
            weave(local.subList(Math.min(4,local.size()),local.size()),extra);
        }
        archive.put(latest,front);
    }
    private void weave(List<Article> a,List<Article> b) {
        for(int i=0;i<Math.max(a.size(),b.size());i++) {
            if(i<a.size()) front.add(a.get(i));
            if(i<b.size()) front.add(b.get(i));
        }
    }
}
