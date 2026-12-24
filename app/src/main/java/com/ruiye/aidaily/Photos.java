package com.ruiye.aidaily;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

final class Photos {
    private static final int LIMIT=18*1024*1024;
    private static final ExecutorService POOL=Executors.newFixedThreadPool(2);
    private final DailyActivity host;
    private final File directory;
    private final List<Future<?>> tasks=new ArrayList<>();

    Photos(DailyActivity host) {
        this.host=host;
        directory=new File(host.getCacheDir(),"pictures");
    }
    void stop() {
        for(Future<?> task:tasks) task.cancel(true);
        tasks.clear();
    }
    private static synchronized void trim(File dir) {
        File[] files=dir.listFiles((d,name)->!name.endsWith(".new"));
        if(files==null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        long sum=0;
        for(File f:files) {
            sum+=f.length();
            if(sum>90L*1024*1024) f.delete();
        }
    }
    private Drawable fetch(String url) throws IOException {
        File path=new File(directory,UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)).toString());
        if(!path.exists()) {
            byte[] data=Feed.download(url,LIMIT);
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            synchronized(Photos.class) {
                if(!path.exists()) Feed.store(new AtomicFile(path),data);
                trim(directory);
            }
        }
        path.setLastModified(System.currentTimeMillis());
        try {
            if(Build.VERSION.SDK_INT>=28) {
                return ImageDecoder.decodeDrawable(ImageDecoder.createSource(path),(decoder,info,src)->{
                    int size=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
                    decoder.setTargetSampleSize(Math.max(1,(size+2047)/2048));
                });
            }
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(path.toString(),opts);
            opts.inSampleSize=Math.max(1,(Math.max(opts.outWidth,opts.outHeight)+2047)/2048);
            opts.inJustDecodeBounds=false;
            Bitmap bitmap=BitmapFactory.decodeFile(path.toString(),opts);
            if(bitmap==null) throw new IOException("无法解码");
            return new BitmapDrawable(host.getResources(),bitmap);
        } catch(IOException | RuntimeException e) { path.delete();throw e; }
    }
    void add(LinearLayout parent,String url,int index) {
        LinearLayout frame=host.add(parent,host.col(),DailyActivity.FULL,DailyActivity.WRAP);
        frame.setBackgroundColor(0xffefece4);
        TextView status=host.add(frame,host.label("正在加载配图…",14,host.muted,false),DailyActivity.FULL,80);
        status.setGravity(Gravity.CENTER);
        host.gap(parent,12);
        tasks.add(POOL.submit(()->{
            try {
                Drawable drawable=fetch(url);
                host.runOnUiThread(()->{
                    if(host.isDestroyed()||host.isFinishing()) return;
                    frame.removeAllViews();
                    ImageView image=host.add(frame,new ImageView(host),DailyActivity.FULL,DailyActivity.WRAP);
                    image.setAdjustViewBounds(true);
                    image.setMaxHeight(host.dp(450));
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    image.setContentDescription("放大配图 "+index);
                    image.setImageDrawable(drawable);
                    if(drawable instanceof Animatable anim) anim.start();
                    host.click(image,0,v->zoom(drawable));
                });
            } catch(Exception e) {
                host.runOnUiThread(()->{
                    status.setText("配图暂不可用 · 在浏览器中查看");
                    host.click(status,0,v->host.open(url));
                });
            }
        }));
    }
    private void zoom(Drawable drawable) {
        Dialog dialog=new Dialog(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout root=new FrameLayout(host);
        root.setBackgroundColor(Color.BLACK);
        ImageView image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable copy=drawable.getConstantState()==null?drawable:drawable.getConstantState().newDrawable();
        image.setImageDrawable(copy);
        if(copy instanceof Animatable anim) anim.start();
        root.addView(image,-1,-1);
        ScaleGestureDetector detector=new ScaleGestureDetector(host,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector d) {
                float z=Math.max(1,Math.min(6,image.getScaleX()*d.getScaleFactor()));
                image.setScaleX(z);image.setScaleY(z);
                if(z==1) {image.setTranslationX(0);image.setTranslationY(0);}
                return true;
            }
        });
        root.setContentDescription("关闭大图");
        root.setOnClickListener(v->dialog.dismiss());
        GestureDetector gesture=new GestureDetector(host,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(android.view.MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(MotionEvent e){return root.performClick();}
            @Override public boolean onDoubleTap(MotionEvent e) {
                float z=image.getScaleX()>1?1:2.5f;
                image.setScaleX(z);image.setScaleY(z);image.setTranslationX(0);image.setTranslationY(0);
                return true;
            }
            @Override public boolean onScroll(MotionEvent first,MotionEvent last,float dx,float dy) {
                if(detector.isInProgress()) return false;
                float mx=image.getWidth()*(image.getScaleX()-1)/2;
                float my=image.getHeight()*(image.getScaleY()-1)/2;
                image.setTranslationX(Math.min(mx,Math.max(-mx,image.getTranslationX()-dx)));
                image.setTranslationY(Math.min(my,Math.max(-my,image.getTranslationY()-dy)));
                return true;
            }
        });
        root.setOnTouchListener((v,event)->{detector.onTouchEvent(event);gesture.onTouchEvent(event);return true;});
        ImageView close=host.pad(host.icon(R.drawable.ic_close,Color.WHITE),12,12,12,12);
        close.setContentDescription("关闭大图");close.setBackground(host.round(0x80000000,26));
        close.setOnClickListener(v->dialog.dismiss());
        root.addView(close,new FrameLayout.LayoutParams(host.dp(48),host.dp(48),Gravity.TOP|Gravity.END));
        dialog.setContentView(root);
        dialog.show();
    }
}
