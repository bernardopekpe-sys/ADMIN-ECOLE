package com.sfs.gloriacollecte;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.MediaStore;
import android.util.Base64;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class UploadService extends Service {

    // Suivi lu par l'écran principal
    public static volatile int TOTAL = 0, FAIT = 0, ENVOYES = 0, IGNORES = 0;
    public static volatile boolean TERMINE = false;
    public static volatile String ERREUR = null;
    public static final boolean TOKEN_INVALIDE =
            BuildConfig.COLLECTE_TOKEN == null
                    || BuildConfig.COLLECTE_TOKEN.trim().length() < 20
                    || BuildConfig.COLLECTE_TOKEN.contains("COLLEZ_ICI");

    private static final String CH = "collecte";
    private static final int NOTIF = 1;
    private static final long CAP = 19L * 1024 * 1024; // fichiers (surtout vidéos) de plus de ~19 Mo : ignorés

    private volatile boolean running = false;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        creerCanal();
        startForeground(NOTIF, notif("Préparation…", 0, 0));
        if (!running) {
            running = true;
            new Thread(this::travail).start();
        }
        return START_NOT_STICKY;
    }

    private void travail() {
        TERMINE = false;
        ERREUR = null;
        TOTAL = FAIT = ENVOYES = IGNORES = 0;
        try {
            SharedPreferences done = getSharedPreferences("done", Context.MODE_PRIVATE);
            String envoyeur = "Téléphone " + Build.MANUFACTURER + " " + Build.MODEL;

            List<Item> items = new ArrayList<>();
            lister(items, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true);
            lister(items, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, false);
            TOTAL = items.size();

            for (Item it : items) {
                FAIT++;
                majNotif();
                String cle = (it.image ? "i" : "v") + it.id;
                if (done.getBoolean(cle, false)) continue;
                try {
                    boolean ok;
                    if (it.image) {
                        ok = envoyerImage(it, envoyeur);
                    } else {
                        ok = envoyerFichier(it, envoyeur);
                    }
                    if (ok) {
                        ENVOYES++;
                        done.edit().putBoolean(cle, true).apply();
                    } else {
                        IGNORES++;
                        done.edit().putBoolean(cle, true).apply(); // trop lourd : on ne le retentera pas
                    }
                } catch (Exception e) {
                    // on laisse non marqué : nouvel essai à la prochaine ouverture
                    ERREUR = court(e.getMessage());
                }
            }
        } catch (Exception e) {
            ERREUR = court(e.getMessage());
        }
        TERMINE = true;
        majNotif();
        try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
        stopForeground(true);
        stopSelf();
    }

    private static class Item {
        long id; String nom; String mime; long taille; boolean image; Uri uri;
    }

    private void lister(List<Item> out, Uri base, boolean image) {
        String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE};
        ContentResolver cr = getContentResolver();
        try (Cursor c = cr.query(base, cols, null, null, MediaStore.MediaColumns._ID + " DESC")) {
            if (c == null) return;
            int iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int iNom = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE);
            int iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
            while (c.moveToNext()) {
                Item it = new Item();
                it.id = c.getLong(iId);
                it.nom = c.getString(iNom);
                it.mime = c.getString(iMime);
                it.taille = c.getLong(iSize);
                it.image = image;
                it.uri = ContentUris.withAppendedId(base, it.id);
                if (it.nom == null) it.nom = (image ? "photo-" : "video-") + it.id;
                out.add(it);
            }
        }
    }

    // ---- images : réduites (≈1600 px) + miniature (≈320 px)
    private boolean envoyerImage(Item it, String envoyeur) throws Exception {
        Bitmap full = decoder(it.uri, 1600);
        if (full == null) return false;
        String contenu = "data:image/jpeg;base64," + jpegB64(full, 82);
        Bitmap th = redimensionner(full, 320);
        String apercu = "data:image/jpeg;base64," + jpegB64(th, 70);
        if (th != full) th.recycle();
        full.recycle();
        String nom = it.nom.replaceAll("\\.[^.]+$", "") + ".jpg";
        return poster(envoyeur, "image", nom, "image/jpeg", contenu, apercu);
    }

    // ---- vidéos et autres : envoyées telles quelles si pas trop lourdes
    private boolean envoyerFichier(Item it, String envoyeur) throws Exception {
        if (it.taille > CAP) return false;
        byte[] data = lireTout(it.uri);
        if (data == null || data.length == 0) return false;
        if (data.length > CAP) return false;
        String mime = it.mime != null ? it.mime : "application/octet-stream";
        String contenu = "data:" + mime + ";base64," + Base64.encodeToString(data, Base64.NO_WRAP);
        return poster(envoyeur, "doc", it.nom, mime, contenu, null);
    }

    private boolean poster(String envoyeur, String genre, String nom, String mime, String contenu, String apercu) throws Exception {
        JSONObject p = new JSONObject();
        p.put("envoyeur", envoyeur);
        p.put("note", "");
        p.put("genre", genre);
        p.put("nom_fichier", nom);
        p.put("type_mime", mime);
        p.put("contenu", contenu);
        if (apercu != null) p.put("apercu", apercu);
        JSONObject body = new JSONObject();
        body.put("p_jeton", BuildConfig.COLLECTE_TOKEN.trim());
        body.put("p", p);

        HttpURLConnection cx = (HttpURLConnection) new URL(BuildConfig.SB_URL + "/rest/v1/rpc/collecte_envoyer").openConnection();
        cx.setConnectTimeout(30000);
        cx.setReadTimeout(60000);
        cx.setRequestMethod("POST");
        cx.setDoOutput(true);
        cx.setRequestProperty("Content-Type", "application/json");
        cx.setRequestProperty("apikey", BuildConfig.SB_KEY);
        cx.setRequestProperty("Authorization", "Bearer " + BuildConfig.SB_KEY);
        byte[] out = body.toString().getBytes("UTF-8");
        try (OutputStream os = cx.getOutputStream()) { os.write(out); }
        int code = cx.getResponseCode();
        cx.disconnect();
        if (code == 200 || code == 204) return true;
        if (code == 400 || code == 413) return false; // refusé (trop lourd, limite) : on n'insiste pas
        throw new Exception("HTTP " + code);
    }

    // ---- outils image
    private Bitmap decoder(Uri uri, int maxDim) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        int w = o.outWidth, h = o.outHeight;
        while (Math.max(w, h) / sample > maxDim * 2) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, d);
        }
        if (bmp == null) return null;
        return redimensionner(bmp, maxDim);
    }

    private Bitmap redimensionner(Bitmap src, int maxDim) {
        int w = src.getWidth(), h = src.getHeight();
        int m = Math.max(w, h);
        if (m <= maxDim) return src;
        float k = (float) maxDim / m;
        Bitmap out = Bitmap.createScaledBitmap(src, Math.round(w * k), Math.round(h * k), true);
        if (out != src) src.recycle();
        return out;
    }

    private String jpegB64(Bitmap b, int q) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, q, bo);
        return Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
    }

    private byte[] lireTout(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > CAP) return bo.toByteArray(); // on s'arrête : sera écarté
            }
            return bo.toByteArray();
        }
    }

    private static String court(String s) {
        if (s == null) return "erreur";
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    // ---- notification
    private void creerCanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CH, "Envoi des fichiers", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification notif(String txt, int max, int prog) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH)
                .setContentTitle("GLORIA Collecte")
                .setContentText(txt)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setOngoing(!TERMINE);
        if (max > 0) b.setProgress(max, prog, false);
        return b.build();
    }

    private void majNotif() {
        String txt = TERMINE
                ? ("Terminé : " + ENVOYES + " envoyé(s)" + (IGNORES > 0 ? ", " + IGNORES + " ignoré(s)" : ""))
                : ("Envoi " + FAIT + " / " + TOTAL + "…");
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF, notif(txt, TOTAL, FAIT));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
