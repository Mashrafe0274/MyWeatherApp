package com.mashrafe.myweatherapp;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Minimal provider so result-card PNGs in cache can be shared on old Android. */
public class ShareProvider extends ContentProvider {
    @Override public boolean onCreate(){ return true; }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)
            throws FileNotFoundException {
        String name=uri.getLastPathSegment();
        if(name==null||name.contains("/")||name.contains(".."))
            throw new FileNotFoundException("bad name");
        File f=new File(getContext().getCacheDir(),name);
        if(!f.exists()) throw new FileNotFoundException(name);
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri){ String n=uri.getLastPathSegment();
        return n!=null&&n.endsWith(".apk")?"application/vnd.android.package-archive":"image/png"; }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){ return null; }
    @Override public Uri insert(Uri u,ContentValues v){ return null; }
    @Override public int delete(Uri u,String s,String[] a){ return 0; }
    @Override public int update(Uri u,ContentValues v,String s,String[] a){ return 0; }
    public static Uri uriFor(android.content.Context ctx,File f){
        return new Uri.Builder().scheme("content")
                .authority(ctx.getPackageName()+".fileprovider")
                .appendPath(f.getName()).build();
    }
}
