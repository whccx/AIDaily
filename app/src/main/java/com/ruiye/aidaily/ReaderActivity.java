package com.ruiye.aidaily;

import android.content.*;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONException;

public class ReaderActivity extends DailyActivity {
    private Article article;
    private LinearLayout body;
    private ImageView bookmark;
    private Photos photos;
    private TextView pending, languageSwitch, languageInfo;
    private ImageView mark;
    private boolean original;
    private LocalTranslation zh;
    private final Map<TextView,String> fields=new LinkedHashMap<>();
    private final Runnable updateLanguage=this::updateLanguage;
    private void bindEnglish(TextView view,String text) {
        if(!LocalTranslation.english(text))return;
        fields.put(view,text);
        zh.request(text);
    }
    private void updateLanguage() {
        if(languageSwitch==null || isDestroyed())return;
        boolean have=false,working=false,error=false;
        for(Map.Entry<TextView,String> entry:fields.entrySet()) {
            String source=entry.getValue();
            TextView view=entry.getKey();
            boolean translated=zh.translated(source);
            String value=original?source:zh.lookup(source);
            if(!value.contentEquals(view.getText()))view.setText(value);
            have|=translated;
            working|=!translated;
            error|=!translated && zh.error(source);
        }
        mark.setVisibility(have&&!original?View.VISIBLE:View.GONE);
        languageInfo.setText(original?"英文原文":error?"翻译未完成":working?"正在本机翻译…":"本机译文");
        languageSwitch.setText(original?"查看译文":error?"重试翻译":"查看原文");
    }
    private void switchLanguage(View v) {
        if(!original && fields.values().stream().anyMatch(t->!zh.translated(t)&&zh.error(t))) zh.retry();
        else original=!original;
        updateLanguage();
    }
    private ScrollView scroll;
    private final List<TextView> paragraphs=new ArrayList<>();
    private int size;
    private final int[] sizes={16,18,20,23};
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try { article=new Article(getIntent().getStringExtra("article")); }
        catch(JSONException e) {finish();return;}
        zh=LocalTranslation.get(this);
        zh.observe(updateLanguage);
        original=state!=null&&state.getBoolean("original");
        photos=new Photos(this);
        size=prefs.getInt("font",1);
        LinearLayout root=col();
        LinearLayout bar=add(root,pad(row(),inset-12,0,inset-12,0),FULL,58);
        button(bar,R.drawable.ic_back,text,"返回",v->finish());
        add(bar,headline("AI 日报",19),0,WRAP,1);
        TextView font=add(bar,label("Aa",19,text,true),48,48);
        font.setGravity(Gravity.CENTER);font.setTypeface(Typeface.SERIF,Typeface.BOLD);
        font.setContentDescription("字号");
        click(font,24,v->sheet("正文字号",new String[]{"小","标准","大","特大"},size,i->{
            size=i;prefs.edit().putInt("font",i).apply();
            for(TextView t:paragraphs) t.setTextSize(sizes[i]);
        }));
        button(bar,R.drawable.ic_share,text,"分享文章",v->{
            Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT,article.title()+"\n"+article.link());
            startActivity(Intent.createChooser(intent,"分享文章"));
        });
        bookmark=button(bar,R.drawable.ic_save,text,"收藏文章",v->{
            article.toggle(saved);bindBookmark(bookmark,article);
        });
        bindBookmark(bookmark,article);
        FrameLayout track=add(root,new FrameLayout(this),FULL,2);
        track.setBackgroundColor(rule);
        View progress=new View(this);progress.setBackgroundColor(accent);
        track.addView(progress,FULL,FULL);progress.setPivotX(0);progress.setScaleX(0);
        scroll=add(root,new ScrollView(this),FULL,0,1);
        scroll.setVerticalScrollBarEnabled(false);
        body=pad(col(),inset,23,inset,30);
        scroll.addView(body);
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->progress.setScaleX(Math.min(1f,(float)y/Math.max(1,body.getHeight()-scroll.getHeight()))));
        show(root);
        layout();
        if(state!=null) scroll.post(()->scroll.scrollTo(0,state.getInt("y")));
        if(article.has("brief")&&!article.has("abstract")) loadBrief();
    }
    @Override protected void onSaveInstanceState(Bundle b) {b.putBoolean("original",original);b.putInt("y",scroll.getScrollY());super.onSaveInstanceState(b);}
    @Override public void onDestroy(){ if(zh!=null)zh.remove(updateLanguage);if(photos!=null)photos.stop();super.onDestroy(); }
    private void layout() {
        photos.stop();
        body.removeAllViews();paragraphs.clear();fields.clear();
        Article a=article;
        add(body,label(a.category()+(a.paired()?"   /   综合报道":""),13,accent,true),FULL,WRAP);
        gap(body,12);
        TextView head=add(body,headline(a.title(),width<390?24:28),FULL,WRAP);
        head.setTextIsSelectable(true);
        if(!a.has("cn"))bindEnglish(head,a.title());
        gap(body,13);
        add(body,label("刊期  "+a.date()+(a.has("count")?"     ·     汇总 "+a.get("count")+" 个来源":""),13,muted,false),FULL,WRAP);
        if(a.has("en") && !a.paired())languageRow();
        else gap(body,19);
        line(body,text);gap(body,18);
        if(a.has("summary")) {
            LinearLayout intro=add(body,row(),FULL,WRAP);
            add(intro,new View(this),3,FULL).setBackgroundColor(accent);
            TextView t=add(intro,pad(label(a.get("summary"),16,sub,false),14,0,0,0),0,WRAP,1);
            t.setLineSpacing(dp(6),1);t.setTextIsSelectable(true);
            gap(body,22);
        }
        if(a.has("bili")||a.has("tube")) action("播放整期视频  ·  "+a.get("jd"),true,v->playIssue(a));
        for(String u:a.lines("videos")) action("播放报道视频",true,v->open(u));
        List<String> images=a.lines("images");
        if(!images.isEmpty()) photos.add(body,images.get(0),1);
        if(a.has("body")) {
            heading("报道详情",a.get("jd"));
            for(String p:a.lines("body")) if(!p.equals(a.get("summary"))) paragraph(p);
        }
        if(a.has("brief")) {
            heading(a.paired()?"相关报道":"新闻摘要",a.get("ad"));
            if(a.paired()) {
                languageRow();
                bindEnglish(paragraph(a.get("en")),a.get("en"));
            }
            if(a.has("abstract")) {
                for(String p:a.lines("abstract")) bindEnglish(paragraph(p),p);
            }
            else {
                pending=add(body,pad(label("正在获取新闻摘要…",15,muted,false),0,12,0,12),FULL,WRAP);
                click(pending,0,v->loadBrief());
            }
        }
        for(int i=1;i<images.size();i++) photos.add(body,images.get(i),i+1);
        heading("阅读原文","");
        if(a.has("issue")) action("中文原文  ·  "+a.get("jd"),false,v->open(a.get("issue")));
        if(a.has("brief")) action("英文原文  ·  "+a.get("ad"),false,v->open(a.get("brief")));
        String origin=a.has("original")?a.get("original"):a.get("originAB");
        if(!origin.isEmpty()) action("原始出处",false,v->open(origin));
        updateLanguage();
    }
    private void languageRow() {
        LinearLayout row=add(body,row(),FULL,WRAP);
        languageInfo=add(row,label("",12,muted,false),WRAP,WRAP);
        gap(row,8);
        mark=credit(row);
        flex(row);
        languageSwitch=add(row,label("",14,accent,true),WRAP,48);
        languageSwitch.setMinimumWidth(dp(64));
        languageSwitch.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        click(languageSwitch,4,this::switchLanguage);
    }
    private TextView paragraph(String p) {
        TextView t=add(body,label(p,sizes[size],text,false),FULL,WRAP);
        t.setTextIsSelectable(true);t.setTypeface(Typeface.SERIF);t.setLineSpacing(dp(8),1);
        paragraphs.add(t);gap(body,18);return t;
    }
    private void heading(String name,String date) {
        gap(body,9);
        LinearLayout heading=add(body,row(),FULL,WRAP);
        add(heading,headline(name,20),0,WRAP,1);
        add(heading,label(date,12,muted,false),WRAP,WRAP);gap(body,12);
    }
    private void action(String title,boolean video,View.OnClickListener listener) {
        LinearLayout row=add(body,pad(row(),14,10,14,10),FULL,WRAP);
        row.setMinimumHeight(dp(50));row.setBackgroundColor(video?tint:0xfff0ece3);
        if(video) add(row,label("▶",16,accent,true),28,WRAP);
        add(row,label(title,14,video?accent:text,true),0,WRAP,1);
        add(row,icon(video?R.drawable.ic_next:R.drawable.ic_external,video?accent:muted),18,18);
        click(row,0,listener);gap(body,13);
    }
    private void loadBrief() {
        pending.setText("正在获取新闻摘要…");pending.setEnabled(false);
        Article initial=article.copy();
        Feed.WORK.execute(()->{
            Article copy=initial;
            try {
                String id=android.net.Uri.parse(copy.link()).getLastPathSegment();
                AtomicFile file=new AtomicFile(new File(getCacheDir(),"detail-v2-"+UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8))));
                if(file.getBaseFile().exists()) copy=new Article(new String(file.readFully(),StandardCharsets.UTF_8));
                else {
                    Sources.detail(copy,new String(Feed.download(copy.link(),4000000),StandardCharsets.UTF_8));
                    if(!copy.has("abstract")) throw new IllegalStateException("缺少摘要");
                    Feed.store(file,copy.json().getBytes(StandardCharsets.UTF_8));
                }
                Article full=copy;
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()) return;
                    article=full;
                    if(article.isSaved(saved)) saved.edit().putString(article.link(),article.json()).apply();
                    layout();
                });
            } catch(Exception e) {
                runOnUiThread(()->{pending.setText("未能获取摘要，点此重试或查看下方原文");pending.setEnabled(true);});
            }
        });
    }
}
