package at.ittrail.werkbank;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.ProxyFileDescriptorCallback;
import android.os.storage.StorageManager;
import android.system.ErrnoException;
import android.system.OsConstants;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Ein Ort zum Speichern, an dem nach 64 KB kein Platz mehr ist. Er läuft in einem eigenen Prozess wie die Ablage einer fremden App. In Java, denn dort gibt es die
 * Bibliothek von Kotlin nicht: Sie steckt nur in der App selbst.
 */
public class FullPlace extends ContentProvider {
  private int written = 0;
  private boolean deleted = false;

  @Override public boolean onCreate() { return true; }
  @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (uri.getPath().endsWith("/zu")) throw new FileNotFoundException("gesperrt");
    HandlerThread thread = new HandlerThread("voll"); thread.start();
    try {
      return getContext().getSystemService(StorageManager.class).openProxyFileDescriptor(ParcelFileDescriptor.MODE_WRITE_ONLY, new ProxyFileDescriptorCallback() {
        @Override public long onGetSize() { return written; }
        @Override public int onWrite(long offset, int size, byte[] data) throws ErrnoException { if (offset + size > 65536) throw new ErrnoException("write", OsConstants.ENOSPC); written += size; return size; }
        @Override public void onFsync() { }
        @Override public void onRelease() { thread.quitSafely(); }
      }, new Handler(thread.getLooper()));
    } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
  }
  @Override public Bundle call(String method, String arg, Bundle extras) {
    if (method.equals("android:deleteDocument")) deleted = true;
    Bundle out = new Bundle(); out.putInt("written", written); out.putBoolean("deleted", deleted);
    if (method.equals("stand")) { written = 0; deleted = false; }
    return out;
  }
  @Override public Cursor query(Uri uri, String[] columns, String where, String[] with, String order) { MatrixCursor c = new MatrixCursor(columns); c.addRow(new Object[] {uri.getPath().endsWith("/zu") ? 5 : written}); return c; }
  @Override public String getType(Uri uri) { return "application/octet-stream"; }
  @Override public Uri insert(Uri uri, ContentValues values) { return null; }
  @Override public int delete(Uri uri, String where, String[] with) { return 0; }
  @Override public int update(Uri uri, ContentValues values, String where, String[] with) { return 0; }
}
