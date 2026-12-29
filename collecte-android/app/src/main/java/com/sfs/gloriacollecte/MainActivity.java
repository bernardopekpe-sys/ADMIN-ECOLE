package com.sfs.gloriacollecte;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ = 42;
    private Button go;
    private ProgressBar bar;
    private TextView status;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable ticker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        go = findViewById(R.id.go);
        bar = findViewById(R.id.bar);
        status = findViewById(R.id.status);

        go.setOnClickListener(v -> demander());

        // Si l'accès est déjà donné, on relance l'envoi tout de suite (pour les nouvelles photos).
        if (aLaPermission()) {
            lancer();
        }
    }

    private boolean aLaPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void demander() {
        if (aLaPermission()) {
            lancer();
            return;
        }
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            p.add(Manifest.permission.READ_MEDIA_IMAGES);
            p.add(Manifest.permission.READ_MEDIA_VIDEO);
            p.add(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            p.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        ActivityCompat.requestPermissions(this, p.toArray(new String[0]), REQ);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ) {
            if (aLaPermission()) {
                lancer();
            } else {
                status.setText("L'accès aux photos n'a pas été autorisé. Rien ne peut être envoyé sans cette autorisation.");
            }
        }
    }

    private void lancer() {
        if (UploadService.TOKEN_INVALIDE) {
            status.setText("L'application n'est pas encore configurée (code de collecte manquant). Contactez l'établissement.");
            return;
        }
        go.setText("Envoi en cours…");
        go.setEnabled(false);
        bar.setVisibility(View.VISIBLE);
        Intent i = new Intent(this, UploadService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            ContextCompat.startForegroundService(this, i);
        } else {
            startService(i);
        }
        suivre();
    }

    private void suivre() {
        if (ticker != null) handler.removeCallbacks(ticker);
        ticker = new Runnable() {
            @Override
            public void run() {
                int total = UploadService.TOTAL;
                int fait = UploadService.FAIT;
                int envoyes = UploadService.ENVOYES;
                int ignores = UploadService.IGNORES;
                if (total > 0) {
                    bar.setMax(total);
                    bar.setProgress(fait);
                }
                if (UploadService.TERMINE) {
                    bar.setVisibility(View.GONE);
                    go.setEnabled(true);
                    go.setText("Renvoyer / vérifier les nouveaux");
                    String msg = "Terminé. " + envoyes + " fichier(s) envoyé(s)";
                    if (ignores > 0) msg += ", " + ignores + " ignoré(s) (trop lourds)";
                    msg += ".";
                    if (UploadService.ERREUR != null) msg += "\nProblème : " + UploadService.ERREUR;
                    status.setText(msg);
                } else {
                    status.setText(total == 0 ? "Lecture de la galerie…" : ("Envoi " + fait + " / " + total + "…"));
                    handler.postDelayed(this, 700);
                }
            }
        };
        handler.post(ticker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ticker != null) handler.removeCallbacks(ticker);
    }
}
