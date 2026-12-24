package com.ruiye.aidaily;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.*;

abstract class DailyActivity extends Activity {
    static final int FULL=MATCH_PARENT, WRAP=WRAP_CONTENT;
    SharedPreferences prefs, saved;
    final int bg=0xfffbf8f0, text=0xff1e1e1b, sub=0xff504d47, muted=0xff70695e,
              accent=0xffb53721, rule=0xffd2cbbd, tint=0xfff6e6dc;
    int inset;
    int width;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("daily",MODE_PRIVATE);
        saved=getSharedPreferences("bookmarks",MODE_PRIVATE);
        width=Math.min(700,getResources().getConfiguration().screenWidthDp);
        inset=width<390?16:22;
        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(bg));
        window.setStatusBarColor(bg);
        if (Build.VERSION.SDK_INT>=27) window.setNavigationBarColor(bg);
        if (Build.VERSION.SDK_INT>=28) window.setNavigationBarDividerColor(0);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | (Build.VERSION.SDK_INT>=27?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
    }

    ImageView credit(LinearLayout parent) {
        ImageView badge=add(parent,icon(R.drawable.translation_credit,0),106,14);
        badge.setContentDescription("由 Google 提供翻译");
        return badge;
    }
    int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    LinearLayout row() {
        LinearLayout l=new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    LinearLayout col() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    void show(View body) {
        FrameLayout frame=new FrameLayout(this);
        frame.addView(body,new FrameLayout.LayoutParams(dp(width),FULL,Gravity.CENTER_HORIZONTAL));
        setContentView(frame);
    }
    <V extends View> V add(LinearLayout parent,V child,int w,int h,float weight) {
        parent.addView(child,new LinearLayout.LayoutParams(w>0?dp(w):w,h>0?dp(h):h,weight));
        return child;
    }
    <V extends View> V add(LinearLayout parent,V child,int w,int h) {
        return add(parent,child,w,h,0);
    }
    <V extends View> V pad(V v,int l,int t,int r,int b) {
        v.setPadding(dp(l),dp(t),dp(r),dp(b));
        return v;
    }
    void gap(LinearLayout l,int n) { add(l,new Space(this),n,n); }
    void flex(LinearLayout l) { add(l,new Space(this),0,0,1); }
    void line(LinearLayout l,int color) {
        View v=new View(this);
        v.setBackgroundColor(color);
        l.addView(v,FULL,Math.max(1,dp(0.7f)));
    }
    GradientDrawable round(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    void click(View v,int radius,View.OnClickListener listener) {
        Drawable ripple=new RippleDrawable(ColorStateList.valueOf(0x19a44627),null,
                round(Color.WHITE,radius));
        v.setForeground(ripple);
        v.setFocusable(true);
        v.setOnClickListener(listener);
    }
    TextView label(CharSequence s,float size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setTextLocale(java.util.Locale.CHINA);
        t.setText(s);
        t.setIncludeFontPadding(false);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    TextView headline(String s,float size) {
        TextView t=label(s,size,text,true);
        t.setTypeface(Typeface.SERIF,Typeface.BOLD);
        if(Build.VERSION.SDK_INT>=29) t.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        t.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        t.setLineSpacing(dp(4),1);
        return t;
    }
    ImageView icon(int res,int color) {
        ImageView i=new ImageView(this);
        i.setImageResource(res);
        if (color!=0) i.setColorFilter(color);
        return i;
    }
    ImageView button(LinearLayout bar,int res,int color,String hint,View.OnClickListener listener) {
        ImageView v=add(bar,pad(icon(res,color),12,12,12,12),48,48);
        v.setContentDescription(hint);
        click(v,24,listener);
        return v;
    }
    void bindBookmark(ImageView v, Article a) {
        boolean on=a.isSaved(saved);
        v.setImageResource(on?R.drawable.ic_saved:R.drawable.ic_save);
        v.setColorFilter(on?accent:muted);
        v.setContentDescription(on?"取消收藏":"收藏文章");
    }
    void sheet(String title,String[] choices,int current,IntConsumer callback) {
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout list=pad(col(),20,18,20,22);
        list.setBackground(round(bg,22));
        add(list,pad(label(title,20,text,true),10,6,10,18),FULL,WRAP);
        for (int i=0;i<choices.length;i++) {
            int pos=i;
            LinearLayout option=pad(row(),12,0,12,0);
            if(i==current) option.setBackground(round(tint,12));
            add(option,label(choices[i],17,i==current?accent:text,i==current),0,WRAP,1);
            if(i==current) add(option,label("✓",20,accent,true),WRAP,WRAP);
            click(option,12,v->{dialog.dismiss();callback.accept(pos);});
            add(list,option,FULL,58);
        }
        ScrollView scroller=new ScrollView(this);
        scroller.addView(list);
        dialog.setContentView(scroller);
        dialog.setCanceledOnTouchOutside(true);
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        dialog.show();
        w.setLayout(dp(width-20),WRAP);
    }
    void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    void open(String link) {
        if(!link.startsWith("https://")) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(link))); }
        catch(ActivityNotFoundException e) { toast("请先安装浏览器或对应平台应用"); }
    }
    void playIssue(Article a) {
        if(a.has("bili")) {
            startActivity(new Intent(this,PlayerActivity.class).putExtra("bili",a.get("bili"))
                    .putExtra("youtube",a.get("tube")).putExtra("day",a.get("jd")));
        } else open(a.get("tube"));
    }
}
