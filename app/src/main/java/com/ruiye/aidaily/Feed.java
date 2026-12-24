package com.ruiye.aidaily;

import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

final class Feed {
    static final ExecutorService WORK=Executors.newFixedThreadPool(3);
    private final File directory;
    Feed(File dir) { directory=dir; }
    static final class Result {
        List<Article> list=Collections.emptyList();
        boolean failed;
        long time;
    }
    // Keep a parsed snapshot so a cold start does not reparse ten complete issues.
    private static final Object CN_LOCK=new Object(), EN_LOCK=new Object();
    private static List<Article> load(AtomicFile snapshot) throws Exception {
        String rows=new String(snapshot.readFully(),StandardCharsets.UTF_8);
        List<Article> items=new ArrayList<>();
        for(String row:rows.split("\n")) {
            if(!row.isEmpty()) items.add(new Article(row));
        }
        return items;
    }
    private static void save(AtomicFile snapshot,List<Article> articles) throws IOException {
        StringBuilder sb=new StringBuilder();
        for(Article a:articles) sb.append(a.json()).append('\n');
        store(snapshot,sb.toString().getBytes(StandardCharsets.UTF_8));
    }
    Result read(boolean juya,boolean online) {
        synchronized(juya?CN_LOCK:EN_LOCK) {
            String url=juya?Sources.JUYA:Sources.BRIEFS;
            AtomicFile raw=new AtomicFile(new File(directory,juya?"juya.xml":"briefs.html"));
            AtomicFile snapshot=new AtomicFile(new File(directory,juya?"juya-v1.jsonl":"briefs-v1.jsonl"));
            Result r=new Result();
            byte[] page=null;
            if(online) {
                try { page=download(url,6_000_000); }
                catch(IOException e) {r.failed=true;Log.w("Daily",url+" "+e.getMessage());}
            }
            byte[] last=null;
            if(raw.getBaseFile().exists()) {
                try { last=raw.readFully(); } catch(IOException e){Log.w("Daily","无法读取原始缓存",e);}
            }
            if(page!=null && !Arrays.equals(page,last)) {
                try {
                    r.list=parse(juya,page);
                    snapshot.delete();
                    store(raw,page);
                    save(snapshot,r.list);
                } catch(Exception|LinkageError e) {
                    r.failed=true;
                    Log.w("Daily",url,e);
                }
            }
            if(r.list.isEmpty() && last!=null) {
                if(snapshot.getBaseFile().exists()) {
                    try {r.list=load(snapshot);}
                    catch(Exception e){Log.w("Daily","索引损坏，重新解析",e);}
                }
                if(r.list.isEmpty()) {
                    try { r.list=parse(juya,last);save(snapshot,r.list); }
                    catch(Exception|LinkageError e){Log.w("Daily","读取缓存失败",e);}
                }
                if(online&&!r.failed) raw.getBaseFile().setLastModified(System.currentTimeMillis());
            }
            r.time=raw.getBaseFile().lastModified();
            return r;
        }
    }
    private List<Article> parse(boolean juya,byte[] data) throws Exception {
        String page=new String(data,StandardCharsets.UTF_8);
        return juya?Sources.juya(page):Sources.briefs(page);
    }
    List<Article> previous(String date) throws Exception {
        if(!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IOException("刊期错误");
        AtomicFile snapshot=new AtomicFile(new File(directory,"briefs-"+date+".jsonl"));
        if(snapshot.getBaseFile().exists()) return load(snapshot);
        List<Article> entries=parse(false,download(Sources.SITE+"/briefing/"+date,6_000_000));
        if(!date.equals(entries.get(0).date())) throw new IOException("刊期与请求不符");
        save(snapshot,entries);
        File[] expired=directory.listFiles((dir,name)->name.startsWith("briefs-20")&&name.endsWith(".jsonl"));
        if(expired!=null) for(File f:expired) if(f.lastModified()<System.currentTimeMillis()-14L*86400000L) f.delete();
        return entries;
    }
    static void store(AtomicFile file,byte[] data) throws IOException {
        FileOutputStream out=file.startWrite();
        try { out.write(data);file.finishWrite(out); }
        catch(IOException e) {file.failWrite(out);throw e;}
    }
    static byte[] download(String url,int limit) throws IOException {
        if(!url.startsWith("https://")) throw new IOException("仅支持 HTTPS");
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(14000);
        conn.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) AIDaily/1.0");
        try {
            if(conn.getResponseCode()!=200) throw new IOException("HTTP "+conn.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()) {
                byte[] chunk=new byte[16384];
                int n;
                while((n=in.read(chunk))!=-1) {
                    if(out.size()+n>limit) throw new IOException("超过下载上限");
                    out.write(chunk,0,n);
                }
            }
            return out.toByteArray();
        } finally { conn.disconnect(); }
    }
}
