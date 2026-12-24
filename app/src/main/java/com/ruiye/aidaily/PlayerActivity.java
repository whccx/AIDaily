package com.ruiye.aidaily;

import android.annotation.SuppressLint;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.regex.*;

public class PlayerActivity extends DailyActivity {
    private WebView player;
    private FrameLayout container;
    private WebChromeClient.CustomViewCallback customCallback;
    private View fullscreen;

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String bili=getIntent().getStringExtra("bili");
        String tube=getIntent().getStringExtra("youtube");
        Matcher match=Pattern.compile("^https://(?:www\\.)?bilibili\\.com/video/(BV[A-Za-z0-9]+)").matcher(bili);
        if(!match.find()) {open(bili);finish();return;}
        String embed="https://player.bilibili.com/player.html?bvid="+match.group(1)+"&p=1&autoplay=0&playsinline=1";
        LinearLayout page=col();
        LinearLayout toolbar=add(page,pad(row(),inset-12,0,inset-12,0),FULL,58);
        button(toolbar,R.drawable.ic_back,text,"返回",v->finish());
        add(toolbar,headline("整期视频",20),0,WRAP,1);
        button(toolbar,R.drawable.ic_external,text,"前往哔哩哔哩",v->open(bili));
        line(page,text);
        container=add(page,new FrameLayout(this),FULL,Math.round(width*9/16f));
        container.setBackgroundColor(Color.BLACK);
        player=new WebView(this);
        player.setBackgroundColor(Color.BLACK);
        container.addView(player,new FrameLayout.LayoutParams(FULL,FULL));
        WebSettings settings=player.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setDomStorageEnabled(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        player.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                if(!request.isForMainFrame())return false;
                android.util.Log.d("Daily", "Player → "+request.getUrl().getHost()+request.getUrl().getPath());
                if("https".equals(request.getUrl().getScheme()) && ("player.bilibili.com".equals(request.getUrl().getHost()) || ("www.bilibili.com".equals(request.getUrl().getHost()) && request.getUrl().getPath().startsWith("/blackboard/webplayer/"))))return false;
                if(request.hasGesture()) open(request.getUrl().toString());
                return true;
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest req,WebResourceError error) {
                if(req.isForMainFrame()) toast("播放器加载失败，请用下方平台打开");
            }
        });
        player.setWebChromeClient(new WebChromeClient(){
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if(fullscreen!=null){callback.onCustomViewHidden();return;}
                fullscreen=view;
                customCallback=callback;
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                addContentView(view,new FrameLayout.LayoutParams(FULL,FULL));
            }
            @Override public void onHideCustomView(){exitScreen();}
        });
        LinearLayout bottom=add(page,pad(col(),inset,14,inset,12),FULL,WRAP);
        add(bottom,headline("AI 日报  ·  "+getIntent().getStringExtra("day"),19),FULL,WRAP);
        gap(bottom,6);
        LinearLayout sites=add(bottom,row(),FULL,WRAP);
        platform(sites,"哔哩哔哩 ↗",v->open(bili));
        if(tube!=null&&!tube.isEmpty()) platform(sites,"YouTube ↗",v->open(tube));
        line(bottom,rule);
        ScrollView contents=add(page,new ScrollView(this),FULL,0,1);
        LinearLayout news=pad(col(),inset,0,inset,18);
        contents.addView(news);
        add(news,headline("本期新闻",18),FULL,42);
        String day=getIntent().getStringExtra("day");
        Feed.WORK.execute(()->{
            Feed.Result cache=new Feed(getFilesDir()).read(true,false);
            runOnUiThread(()->{
                if(isFinishing() || isDestroyed()) return;
                int index=0;
                for(Article a:cache.list) {
                    if(!a.date().equals(day))continue;
                    LinearLayout item=add(news,pad(row(),0,14,0,14),FULL,WRAP);
                    TextView n=add(item,label(String.format(java.util.Locale.US,"%02d",++index),19,accent,true),38,WRAP);
                    n.setTypeface(Typeface.SERIF,Typeface.BOLD_ITALIC);
                    add(item,headline(a.title(),16),0,WRAP,1);
                    add(item,icon(R.drawable.ic_next,muted),18,18);
                    line(news,rule);
                    click(item,0,v->startActivity(new android.content.Intent(this,ReaderActivity.class).putExtra("article",a.json())));
                }
                if(index==0)news.setVisibility(View.GONE);
            });
        });
        show(page);
        player.loadUrl(embed);
    }
    private void platform(LinearLayout bar,String name,View.OnClickListener listener) {
        TextView t=add(bar,label(name,15,accent,true),0,48,1);
        click(t,0,listener);
    }
    private void exitScreen() {
        if(fullscreen==null)return;
        ((ViewGroup)fullscreen.getParent()).removeView(fullscreen);
        fullscreen=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        customCallback.onCustomViewHidden();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        View page=(View)container.getParent();
        page.getLayoutParams().width=dp(Math.min(700,c.screenWidthDp));
        container.getLayoutParams().height=dp(Math.min(c.screenHeightDp-75,Math.round(Math.min(700,c.screenWidthDp)*9/16f)));
        page.requestLayout();
    }
    @Override public void onBackPressed() {if(fullscreen!=null) exitScreen(); else finish();}
    @Override protected void onPause(){if(player!=null)player.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(player!=null)player.onResume();}
    @Override protected void onDestroy(){
        if(player!=null){container.removeView(player); player.destroy();}
        super.onDestroy();
    }
}
