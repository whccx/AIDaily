package com.ruiye.aidaily;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.*;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

/** The queue and model belong to the process. Only the model manager uses the network. */
final class LocalTranslation {
    private static LocalTranslation instance;
    static synchronized LocalTranslation get(Context context) {
        if(instance==null) instance=new LocalTranslation(context.getApplicationContext());
        return instance;
    }

    private static final String TAG="DailyTranslate";
    private static final Pattern ENGLISH=Pattern.compile("[a-zA-Z]{2,}");
    private static final Pattern CHINESE=Pattern.compile("[\\p{IsHan}]");
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Runnable> listeners=new HashSet<>();
    private final LinkedHashSet<String> waiting=new LinkedHashSet<>();
    private final Set<String> failed=new HashSet<>();
    private final Set<String> queued=new HashSet<>();
    private final Map<String,String> results=new HashMap<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Store store;
    private final Translator client;
    private boolean loading,ready,unavailable;
    private int generation;

    private LocalTranslation(Context app) {
        store=new Store(app);
        client=Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.CHINESE).build());
    }
    void observe(Runnable r){listeners.add(r);}
    void remove(Runnable r){listeners.remove(r);}
    private boolean scheduled;
    private final Runnable update=()->{
        scheduled=false;
        for(Runnable r:new ArrayList<>(listeners)) r.run();
    };
    private void notifyLater(){
        if(!scheduled) {
            scheduled=true;
            main.postDelayed(update,140);
        }
    }
    static boolean english(String text) {
        return text!=null && !CHINESE.matcher(text).find() && ENGLISH.matcher(text).find();
    }
    String lookup(String text) {return results.getOrDefault(text,text);}
    boolean translated(String text) {return results.containsKey(text);}
    boolean error(String text) {return failed.contains(text) || unavailable;}
    String status(){
        if(unavailable) return "语言包未就绪，点按重试";
        if(loading) return "正在准备英译中语言包，请保持 Wi-Fi 连接";
        if(!failed.isEmpty()) return "部分内容翻译失败，点按重试";
        if(ready) return "离线语言包已就绪";
        return "本机翻译";
    }
    boolean needsNotice(){return loading||unavailable||!failed.isEmpty();}
    void retry() {
        unavailable=false;
        List<String> retry=new ArrayList<>(failed);
        failed.clear();
        for(String text:retry) request(text);
        if(!waiting.isEmpty()) prepare();
        notifyLater();
    }
    void request(String text) {
        if(text==null||text.isEmpty()||translated(text)||failed.contains(text)||queued.contains(text)||!english(text)) return;
        queued.add(text);
        worker.execute(()->{
            String hit=store.lookup(text);
            main.post(()->{
                if(hit!=null) {
                    results.put(text,hit);
                    queued.remove(text);
                    notifyLater();
                } else if(ready) run(text);
                else {
                    waiting.add(text);
                    prepare();
                }
            });
        });
    }
    private void prepare() {
        if(loading||ready||unavailable) return;
        loading=true;
        notifyLater();
        int id=++generation;
        var model=new TranslateRemoteModel.Builder(TranslateLanguage.CHINESE).build();
        RemoteModelManager.getInstance().isModelDownloaded(model)
            .continueWithTask(task->{
                if(task.isSuccessful()&&Boolean.TRUE.equals(task.getResult())) return Tasks.<Void>forResult(null);
                return client.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build());
            }).addOnSuccessListener(v->{
                if(id!=generation) return;
                ready=true;loading=false;unavailable=false;
                Log.i(TAG,"EN-ZH ready; pending="+waiting.size());
                for(String text:waiting) run(text);
                waiting.clear();
                notifyLater();
            }).addOnFailureListener(e->{
                if(id!=generation) return;
                loading=false;unavailable=true;
                Log.w(TAG,"Model unavailable: "+e.getClass().getSimpleName());
                notifyLater();
            });
        main.postDelayed(()->{
            if(id==generation && loading) {
                loading=false;unavailable=true;notifyLater();
            }
        },120000);
    }
    private void run(String text) {
        worker.execute(()->{
            try {
                String result=Terminology.translate(text, s->Tasks.await(client.translate(s),50,TimeUnit.SECONDS));
                if(result.isEmpty()) throw new IllegalStateException("Empty translation");
                store.save(text,result);
                main.post(()->{
                    queued.remove(text);results.put(text,result);
                    if(queued.isEmpty()) Log.i(TAG,"Translation queue complete, available="+results.size());
                    notifyLater();
                });
            } catch(Exception e) {
                Log.w(TAG,"Translation failed: "+e.getClass().getSimpleName());
                main.post(()->{
                    failed.add(text);queued.remove(text);notifyLater();
                });
            }
        });
    }
    // A content change necessarily misses the cache. The original article stays untouched.
    private static final class Store extends SQLiteOpenHelper {
        Store(Context app){super(app,"translations.db",null,1);}
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE texts (source TEXT PRIMARY KEY, zh TEXT NOT NULL)");
        }
        @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}
        String lookup(String source) {
            try(Cursor c=getReadableDatabase().rawQuery("SELECT zh FROM texts WHERE source=?",new String[]{source})) {
                return c.moveToFirst()?c.getString(0):null;
            } catch(SQLiteException e) {Log.w(TAG,"Cache read unavailable");return null;}
        }
        void save(String source,String value) {
            try {getWritableDatabase().execSQL("INSERT OR REPLACE INTO texts VALUES (?,?)",new Object[]{source,value});}
            catch(SQLiteException e){Log.w(TAG,"Cache write unavailable");}
        }
    }
}
