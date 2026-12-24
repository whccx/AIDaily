package com.ruiye.aidaily;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends DailyActivity {
    private final List<Article> visible=new ArrayList<>();
    private final List<String> dates=new ArrayList<>();
    private Digest digest;
    private Feed.Result cn,en;
    private ListView list;
    private LinearLayout header,nav;
    private TextView status,languageStatus;
    private LocalTranslation zh;
    private final Runnable translationsChanged=()->{
        if(isFinishing()||isDestroyed()) return;
        languageStatus.setVisibility(zh.needsNotice()?View.VISIBLE:View.GONE);
        languageStatus.setText(zh.status());
        if(this.searching)render(false);else this.adapter.notifyDataSetChanged();
    };
    @Override protected void onDestroy() {
        zh.remove(translationsChanged);
        super.onDestroy();
    }
    private EditText search;
    private int tab,filter;
    private String date="",query="";
    private boolean searching,loading,reader;
    private long lastSync;
    private final String[] filters={"综合日报","仅看中文来源","仅看英文来源","两站共同报道"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if(b!=null) {
            tab=b.getInt("tab"); filter=b.getInt("filter"); date=b.getString("day","");
            query=b.getString("q",""); searching=b.getBoolean("search");
        }
        LinearLayout root=col();
        header=add(root,col(),FULL,WRAP);
        status=add(root,pad(label("",13,accent,false),inset,7,inset,7),FULL,WRAP);
        status.setBackgroundColor(tint);
        click(status,0,v->refresh(true));
        zh=LocalTranslation.get(this);
        zh.observe(translationsChanged);
        languageStatus=add(root,pad(label(zh.status(),13,accent,false),inset,9,inset,9),FULL,WRAP);
        languageStatus.setVisibility(zh.needsNotice()?View.VISIBLE:View.GONE);
        click(languageStatus,0,v->zh.retry());
        list=add(root,new ListView(this),FULL,0,1);
        list.setDivider(null); list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(adapter);
        line(root,rule);
        nav=add(root,row(),FULL,68);
        show(root);
        chrome();
        render(true);
        refresh(false);
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        b.putInt("tab",tab); b.putInt("filter",filter); b.putString("day",date);
        b.putString("q",query); b.putBoolean("search",searching);
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume() {
        super.onResume();
        if(reader) {reader=false;render(false);}
        if(lastSync>0 && System.currentTimeMillis()-lastSync>900000) refresh(false);
    }
    private void refresh(boolean manual) {
        if(loading) return;
        loading=true;
        if(manual || digest==null) message("正在更新日报…");
        boolean cold=digest==null;
        for(boolean juya:new boolean[]{true,false}) {
            Feed source=new Feed(getFilesDir());
            Feed.WORK.execute(()->{
                if(cold) {
                    Feed.Result cached=source.read(juya,false);
                    runOnUiThread(()->accept(cached,juya,false));
                }
                Feed.Result r=source.read(juya,true);
                runOnUiThread(()->accept(r,juya,true));
            });
        }
    }
    private int received;
    private final Map<String,List<Article>> past=new HashMap<>();
    private final Set<String> pendingDays=new HashSet<>();
    private void history(String day) {
        if(cn==null || digest==null || digest.archive.isEmpty() || day.isEmpty() || day.equals(digest.archive.firstKey())
                || past.containsKey(day) || !pendingDays.add(day)) return;
        List<Article> eligible=new ArrayList<>();
        for(Article a:cn.list) if(a.date().compareTo(day)<=0) eligible.add(a);
        Feed.WORK.execute(()->{
            try {
                List<Article> ab=new Feed(getFilesDir()).previous(day);
                Digest issue=new Digest(eligible,ab);
                runOnUiThread(()->{
                    pendingDays.remove(day);
                    if(isDestroyed() || isFinishing())return;
                    past.put(day,issue.front);
                    digest.archive.put(day,issue.front);
                    if(date.equals(day)||archivePage()) render(false);
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    pendingDays.remove(day);
                    if(date.equals(day) && !isDestroyed()) toast("该期英文来源暂不可用，显示中文报道");
                });
            }
        });
    }
    private void accept(Feed.Result result,boolean juya,boolean fresh) {
        if(isDestroyed()||isFinishing()) return;
        if(juya) cn=result; else en=result;
        if(fresh) received++;
        if(cn==null || en==null) return;
        if(!fresh && cn.list.isEmpty() && en.list.isEmpty()) return;
        digest=new Digest(cn.list,en.list);
        digest.archive.putAll(past);
        if(!fresh && !digest.front.isEmpty()) message("");
        if(!date.isEmpty()&&!digest.archive.isEmpty())history(date);
        if(received==2) {
            received=0; loading=false; lastSync=System.currentTimeMillis();
            String error=cn.failed?(en.failed?"两个来源":"中文来源"):(en.failed?"英文来源":"");
            message(error.isEmpty()?"":error+"更新失败，"+(digest.front.isEmpty()?"暂无缓存":"显示可用内容")+" · 点此重试");
            long paired=digest.front.stream().filter(Article::paired).count();
            android.util.Log.i("Daily","中文来源 "+cn.list.size()+" 条, 英文来源 "+en.list.size()+
                    " 条, 合并 "+paired+" 条, 首页 "+digest.front.size()+" 条");
        }
        render(false);
    }
    private void message(String s) {
        status.setText(s); status.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void menu() {
        String[] options={filters[0],filters[1],filters[2],filters[3],"刷新日报","整期视频","来源与同步"};
        sheet("阅读选项",options,filter,i->{
            if(i<4){filter=i;go(0);}
            else if(i==4) refresh(true);
            else if(i==5) video();
            else info();
        });
    }
    private void video() {
        if(cn!=null) for(Article a:cn.list) {
            if(a.has("bili")||a.has("tube")) {playIssue(a);return;}
        }
        toast("暂无视频，请稍后刷新");
    }
    private String syncTime(Feed.Result r) {
        if(r==null || r.list.isEmpty()) return "暂无内容";
        return "最新刊期 "+r.list.get(0).date()+"\n上次同步 "+new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA).format(r.time)
                +(r.failed?"（缓存）":"");
    }
    private void info() {
        new AlertDialog.Builder(this).setTitle("来源与同步")
            .setMessage("中文来源\n"+syncTime(cn)+"\n\n英文来源\n"+syncTime(en)
                  +"\n\n首页按名称和版本合并相邻刊期的报道。打开往期时补充当日英文报道。\n\nGoogle ML Kit · "+zh.status()+"\n翻译在本机进行，译文仅供参考，详情页可切换原文。")
            .setPositiveButton("知道了",null).setNeutralButton("中文来源",(d,i)->open("https://daily.juya.uk/"))
            .setNegativeButton("英文来源",(d,i)->open(Sources.BRIEFS)).show();
    }
    private void go(int t) {
        if(searching) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(header.getWindowToken(),0);
        searching=false;query="";date="";tab=t;
        chrome();render(true);
    }
    private void startSearch() {
        searching=true; chrome();render(true);
        search.requestFocus();
        search.post(()->getSystemService(InputMethodManager.class).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT));
    }
    @Override public void onBackPressed() {
        if(searching) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(header.getWindowToken(),0);
            searching=false; query=""; chrome();render(true);
        } else if(!date.isEmpty()) go(1);
        else if(tab!=0 || filter!=0) {filter=0;go(0);}
        else super.onBackPressed();
    }
    private void chrome() {
        header.removeAllViews(); nav.removeAllViews();
        LinearLayout bar=add(header,pad(row(),inset-12,0,inset-12,0),FULL,WRAP);
        bar.setMinimumHeight(dp(searching?60:72));
        if(searching) {
            button(bar,R.drawable.ic_back,text,"关闭搜索",v->onBackPressed());
            search=add(bar,new EditText(this),0,WRAP,1);
            search.setHint("搜索标题、正文或来源");search.setHintTextColor(muted);
            search.setTextColor(text);search.setTextSize(17); search.setSingleLine();
            search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            search.setText(query);search.setSelection(query.length());
            search.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int st,int c,int a){}
                public void onTextChanged(CharSequence s,int st,int b,int c){query=s.toString();render(true);}
                public void afterTextChanged(Editable s){}
            });
            button(bar,R.drawable.ic_close,muted,"清空",v->search.setText(""));
        } else {
            boolean back=!date.isEmpty();
            button(bar,back?R.drawable.ic_back:R.drawable.ic_menu,text,back?"返回往期":"阅读选项",v->{
                if(back) go(1);else menu();
            });
            String title=tab==0?"AI 日报":tab==1?"往期日报":"我的收藏";
            TextView mast=add(bar,headline(title+".",tab==0?37:28),0,WRAP,1);
            mast.setGravity(Gravity.CENTER);
            SpannableString branded=new SpannableString(title+".");
            branded.setSpan(new ForegroundColorSpan(accent),title.length(),title.length()+1,0);
            mast.setText(branded);
            click(mast,0,v->list.smoothScrollToPosition(0));
            button(bar,R.drawable.ic_search,text,"搜索",v->startSearch());
        }
        LinearLayout border=add(header,pad(col(),inset,0,inset,0),FULL,WRAP);
        add(border,new View(this),FULL,2).setBackgroundColor(text);
        gap(border,3); line(border,text);
        int[] ids={R.drawable.ic_book,R.drawable.ic_calendar,R.drawable.ic_save};
        for(int i=0;i<3;i++){
            int index=i, color=tab==i?accent:muted;
            LinearLayout item=add(nav,col(),0,FULL,1);
            item.setGravity(Gravity.CENTER);
            add(item,icon(ids[i],color),23,23);
            gap(item,4);
            add(item,label(new String[]{"今日","往期","收藏"}[i],12,color,tab==i),WRAP,WRAP);
            item.setSelected(i==tab);
            click(item,0,v->{ if(index==0 && tab==0) filter=0; go(index); });
        }
    }
    private boolean archivePage() {return tab==1 && date.isEmpty()&&!searching;}
    private boolean lead() {return !searching && (tab==0 || !date.isEmpty()) && !visible.isEmpty();}
    private void render(boolean reset) {
        dates.clear();visible.clear();
        if(digest!=null) dates.addAll(digest.archive.keySet());
        List<Article> base=new ArrayList<>();
        if(tab==2) base=Article.saved(saved);
        else if(digest!=null) {
            if(searching) {
                Set<String> seen=new HashSet<>();
                for(List<Article> issue:digest.archive.values()) for(Article a:issue) {
                    if(seen.contains(a.link()) || (a.has("issue")&&seen.contains(a.get("issue")))) continue;
                    seen.add(a.link()); if(a.has("issue"))seen.add(a.get("issue"));
                    base.add(a);
                }
            } else if(!date.isEmpty()) base=digest.archive.getOrDefault(date,Collections.emptyList());
            else base=digest.front;
        }
        for(Article a:base) if(!a.has("cn")) zh.request(a.get("en"));
        for(Article a:base) if(!a.has("summary")) zh.request(a.get("abstract"));
        for(Article a:base) {
            if(searching && !a.matches(query) && !zh.lookup(a.get("en")).contains(query.trim())
                    && !zh.lookup(a.get("abstract")).contains(query.trim())) continue;
            if(tab==0 && !searching && (filter==1&&!a.has("issue")||filter==2&&!a.has("brief")||filter==3&&!a.paired())) continue;
            visible.add(a);
        }
        adapter.notifyDataSetChanged();
        if(reset) list.setSelection(0);
    }
    private final BaseAdapter adapter=new BaseAdapter(){
        public int getCount(){return 1+Math.max(1,archivePage()?dates.size():visible.size());}
        public Object getItem(int i){return i;}
        public long getItemId(int i){return i;}
        public boolean isEnabled(int i){return false;}
        public boolean areAllItemsEnabled(){return false;}
        public View getView(int pos,View old,ViewGroup parent){
            LinearLayout box=pad(col(),inset,0,inset,0);
            if(pos==0) dateStrip(box);
            else if(archivePage() && !dates.isEmpty()) archiveRow(box,dates.get(pos-1));
            else if(archivePage()||visible.isEmpty()) {
                String hint=searching?"没有找到匹配的文章":tab==2?"点按文章旁的书签，即可在这里阅读。":loading?"正在排版本期日报…":"暂无文章";
                TextView t=add(box,pad(label(hint,16,muted,false),0,70,0,0),FULL,WRAP);
                t.setGravity(Gravity.CENTER);
            } else {
                Article a=visible.get(pos-1);
                LinearLayout item=add(box,col(),FULL,WRAP);
                click(item,0,v->{
                    reader=true;
                    startActivity(new Intent(MainActivity.this,ReaderActivity.class).putExtra("article",a.json()));
                });
                if(pos==1 && lead()) {
                    feature(item,a);
                    if(visible.size()>1) ruleHeading(box);
                } else {
                    story(item,a,pos);
                    line(box,rule);
                }
            }
            return box;
        }
    };
    private String dayLabel(String day) {
        try {
            Date d=new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(day);
            return new SimpleDateFormat("yyyy 年 M 月 d 日　EEEE",Locale.CHINA).format(d);
        } catch(ParseException e){return day;}
    }
    private void dateStrip(LinearLayout box) {
        LinearLayout strip=add(box,row(),FULL,WRAP);strip.setMinimumHeight(dp(35));
        String day=date.isEmpty()?(dates.isEmpty()?"":dates.get(0)):date;
        String left=searching?"匹配 "+visible.size()+" 条":tab==2?"已收藏 "+visible.size()+" 条":
                archivePage()?"最近 "+dates.size()+" 期":dayLabel(day);
        String right=tab==0&&filter!=0&&!searching?filters[filter]:"AI DAILY";
        add(strip,label(left,12,sub,false),0,WRAP,1);
        TextView r=add(strip,label(right,12,text,true),WRAP,WRAP);
        r.setTypeface(Typeface.SERIF,Typeface.BOLD);r.setLetterSpacing(.1f);
        line(box,text);
    }
    private void archiveRow(LinearLayout box,String day) {
        List<Article> items=digest.archive.get(day);
        LinearLayout row=add(box,pad(row(),0,19,0,19),FULL,WRAP);
        LinearLayout body=add(row,col(),0,WRAP,1);
        add(body,label(dayLabel(day)+"   ·   "+items.size()+" 条",13,accent,true),FULL,WRAP);
        gap(body,8);
        Article first=items.get(0);
        TextView h=add(body,headline(zh.lookup(first.title()),18),FULL,WRAP);
        h.setMaxLines(2);h.setEllipsize(TextUtils.TruncateAt.END);
        if(zh.translated(first.title())) credit(body);
        add(row,icon(R.drawable.ic_next,muted),20,20);
        click(row,0,v->{date=day;chrome();render(true);history(day);});
        line(box,rule);
    }
    private void bookmark(LinearLayout bar,Article a) {
        ImageView b=button(bar,R.drawable.ic_save,muted,"收藏文章",v->{
            boolean on=a.toggle(saved); bindBookmark((ImageView)v,a);
            if(tab==2&&!on) render(false);
        });
        pad(b,18,14,10,14);
        bindBookmark(b,a);
        ((LinearLayout.LayoutParams)b.getLayoutParams()).rightMargin=-dp(10);
    }
    private String metadata(Article a) {
        return a.category()+(a.paired()?"   ·   综合报道":a.has("brief")?
                (zh.translated(a.title())?"   ·   译文":"   ·   英文"):a.has("bili")?"   ·   含视频版":"");
    }
    private void feature(LinearLayout box,Article a) {
        gap(box,8);
        LinearLayout meta=add(box,row(),FULL,WRAP);
        TextView badge=add(meta,pad(label("今日头条",12,bg,true),8,4,8,4),WRAP,WRAP);
        badge.setText(date.isEmpty()?"今日头条":"本期头条");
        badge.setBackgroundColor(accent);badge.setLetterSpacing(.08f);
        gap(meta,12);
        add(meta,label(metadata(a),12,muted,false),0,WRAP,1);
        bookmark(meta,a);
        TextView head=add(box,headline(zh.lookup(a.title()),width<390?25:width<480?28:32),FULL,WRAP);
        head.setLetterSpacing(-.018f);
        if(!a.intro().isEmpty()) {
            gap(box,10);
            String intro=zh.lookup(a.intro());
            int stop=intro.indexOf('。');
            int next=intro.indexOf('。',stop+1);
            if(next>stop && next<=64) stop=next;
            if(stop>=24 && stop<65) intro=intro.substring(0,stop+1);
            TextView t=add(box,label(intro,width>=480?16:15,sub,false),FULL,WRAP);
            t.setTypeface(Typeface.SERIF);t.setLineSpacing(dp(6),1);
            t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);
        }
        if(zh.translated(a.title())||zh.translated(a.intro())) {gap(box,8);credit(box);}
        gap(box,14);
        ImageView mountains=add(box,icon(R.drawable.mountains,0),FULL,Math.min(164,Math.round((width-2*inset)*.326f)));
        mountains.setScaleType(ImageView.ScaleType.CENTER_CROP);
    }
    private void ruleHeading(LinearLayout box) {
        LinearLayout row=add(box,row(),FULL,52);
        add(row,headline("本期要闻",19),WRAP,WRAP);
        gap(row,12);add(row,new View(this),0,1,1).setBackgroundColor(rule);gap(row,12);
        add(row,label("共 "+visible.size()+" 条",12,muted,false),WRAP,WRAP);
    }
    private void story(LinearLayout box,Article a,int index) {
        LinearLayout row=add(box,pad(row(),0,index==2&&lead()?2:13,0,13),FULL,WRAP);
        row.setGravity(Gravity.TOP);
        TextView n=add(row,label(String.format(Locale.US,"%02d",index),22,accent,true),width<380?37:45,WRAP);
        n.setTypeface(Typeface.SERIF,Typeface.BOLD_ITALIC);
        LinearLayout body=add(row,col(),0,WRAP,1);
        add(body,headline(zh.lookup(a.title()),width>=480?19:17),FULL,WRAP);
        gap(body,7);
        LinearLayout meta=add(body,row(),FULL,WRAP);
        add(meta,label(metadata(a),12,muted,false),0,WRAP,1);
        if(zh.translated(a.title()))credit(meta);
        bookmark(row,a);
        ((LinearLayout.LayoutParams)row.getChildAt(2).getLayoutParams()).topMargin=-dp(10);
    }
}
