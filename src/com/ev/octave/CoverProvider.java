package com.ev.octave;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Size;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/** Album covers for the car's screen and Android's own controls, which can't read the music themselves. Pictures only, and only for them. */
public final class CoverProvider extends ContentProvider {
    static Uri uri(long songId) { return Uri.parse("content://com.ev.octave.covers/" + songId); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "image/jpeg"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        if (!PlayerService.trusted(getContext(), getCallingPackage(), Binder.getCallingUid())) throw new SecurityException("Not for this app");
        final Bitmap b;
        long song;
        try { song = Long.parseLong(String.valueOf(u.getLastPathSegment())); } catch (NumberFormatException e) { throw new FileNotFoundException("No such cover"); }
        long who = Binder.clearCallingIdentity(); // the music is read as Octave, not as the car
        try { b = getContext().getContentResolver().loadThumbnail(Library.uri(song), new Size(320, 320), null); }
        catch (IOException e) { throw new FileNotFoundException("No cover in this file"); }
        catch (RuntimeException e) { throw new FileNotFoundException("Could not read a cover"); }
        finally { Binder.restoreCallingIdentity(who); }
        return openPipeHelper(u, "image/jpeg", null, b, new PipeDataWriter<Bitmap>() {
            @Override public void writeDataToPipe(ParcelFileDescriptor to, Uri u, String type, Bundle x, Bitmap b) {
                try (FileOutputStream o = new FileOutputStream(to.getFileDescriptor())) { b.compress(Bitmap.CompressFormat.JPEG, 88, o); }
                catch (IOException e) { /* the car stopped reading */ }
            }
        });
    }

    @Override public Cursor query(Uri u, String[] c, String w, String[] a, String s) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String w, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
}
