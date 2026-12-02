package fr.planetmc.panneau;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

/**
 * Appli « PlanetMC » : le panneau des serveurs en plein écran (navigateur intégré).
 * L'adresse du panneau se règle au premier lancement et depuis le menu du panneau (« 📱 Adresse du panneau »).
 */
public class MainActivity extends Activity {
    private static final String DEFAUT = "http://192.168.1.60:8100";
    private static final int FICHIER = 1;
    private WebView web;
    private ProgressBar chargement;
    private ValueCallback<Uri[]> choixFichier;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        prefs = getSharedPreferences("panneau", MODE_PRIVATE);
        FrameLayout racine = new FrameLayout(this);
        web = new WebView(this);
        chargement = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        chargement.setMax(100);
        racine.addView(web, new FrameLayout.LayoutParams(-1, -1));
        racine.addView(chargement, new FrameLayout.LayoutParams(-1, 8));
        setContentView(racine);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString(s.getUserAgentString() + " PlanetMCApp/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Pont(), "PlanetMCApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                // liens vers d'autres sites (Discord, site PlanetMC…) : navigateur du téléphone
                if (u.getHost() != null && u.getHost().equals(Uri.parse(adresse()).getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap f) { chargement.setVisibility(View.VISIBLE); }
            @Override public void onPageFinished(WebView v, String url) { chargement.setVisibility(View.GONE); CookieManager.getInstance().flush(); }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) erreur(String.valueOf(e.getDescription()));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) { chargement.setProgress(p); }
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (choixFichier != null) choixFichier.onReceiveValue(null);
                choixFichier = cb;
                try { startActivityForResult(params.createIntent(), FICHIER); }
                catch (Exception ex) { choixFichier = null; return false; }
                return true;
            }
        });
        // téléchargements (sauvegardes, fichiers des serveurs…) avec la session du panneau
        web.setDownloadListener((url, agent, disposition, type, taille) -> {
            try {
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                req.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url));
                req.addRequestHeader("User-Agent", agent);
                String nom = URLUtil.guessFileName(url, disposition, type);
                req.setTitle(nom);
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nom);
                ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
                Toast.makeText(this, "Téléchargement de " + nom + "…", Toast.LENGTH_SHORT).show();
            } catch (Exception ex) {
                Toast.makeText(this, "Téléchargement impossible : " + ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        if (etat != null) web.restoreState(etat);
        else if (!prefs.contains("adresse")) reglages(true);
        else web.loadUrl(adresse());
    }

    private String adresse() { return prefs.getString("adresse", DEFAUT); }

    /** Fenêtre « Adresse du panneau ». */
    void reglages(boolean premier) {
        EditText champ = new EditText(this);
        champ.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        champ.setText(adresse());
        champ.setSelectAllOnFocus(true);
        FrameLayout cadre = new FrameLayout(this);
        int m = (int) (20 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2);
        lp.setMargins(m, m / 2, m, 0);
        cadre.addView(champ, lp);
        new AlertDialog.Builder(this)
            .setTitle("Adresse du panneau")
            .setMessage("Chez toi (Wi-Fi) : " + DEFAUT + "\nDepuis l'extérieur : l'adresse publique du panneau.")
            .setView(cadre)
            .setCancelable(!premier)
            .setPositiveButton("Ouvrir", (d, w) -> {
                String a = champ.getText().toString().trim();
                if (a.isEmpty()) a = DEFAUT;
                if (!a.startsWith("http://") && !a.startsWith("https://")) a = "http://" + a;
                while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
                prefs.edit().putString("adresse", a).apply();
                web.loadUrl(a);
            })
            .setNegativeButton(premier ? "Par défaut" : "Annuler", (d, w) -> {
                if (premier) { prefs.edit().putString("adresse", DEFAUT).apply(); web.loadUrl(DEFAUT); }
            })
            .show();
    }

    /** Panneau injoignable : page d'aide avec « Réessayer » et « Changer l'adresse ». */
    private void erreur(String detail) {
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
            + "<body style='background:#0f1216;color:#e6e9ee;font-family:sans-serif;padding:28px;text-align:center'>"
            + "<h2>Panneau injoignable</h2><p style='color:#8b95a3'>" + adresse() + "<br><small>" + detail.replace("<", "&lt;") + "</small></p>"
            + "<p style='color:#8b95a3'>Es-tu bien sur le Wi-Fi de la maison ? Le PC des serveurs est-il allumé ?</p>"
            + "<p><button style='font-size:17px;padding:12px 22px;margin:6px;border-radius:10px;border:0;background:#2ea043;color:#fff' onclick='PlanetMCApp.recharger()'>Réessayer</button>"
            + "<button style='font-size:17px;padding:12px 22px;margin:6px;border-radius:10px;border:1px solid #2a313b;background:#1e232b;color:#e6e9ee' onclick='PlanetMCApp.reglages()'>Changer l'adresse</button></p>"
            + "</body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    /** Appelé depuis la page (bouton « 📱 Adresse du panneau » du menu, page d'erreur). */
    private class Pont {
        @JavascriptInterface public void reglages() { runOnUiThread(() -> MainActivity.this.reglages(false)); }
        @JavascriptInterface public void recharger() { runOnUiThread(() -> web.loadUrl(adresse())); }
    }

    @Override
    protected void onActivityResult(int code, int resultat, Intent data) {
        if (code == FICHIER && choixFichier != null) {
            choixFichier.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultat, data));
            choixFichier = null;
            return;
        }
        super.onActivityResult(code, resultat, data);
    }

    /** Retour : ferme d'abord la fenêtre ou le menu ouvert du panneau, sinon page précédente, sinon quitte. */
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 1}"
            + "var a=document.getElementById('app');if(a&&a.classList.contains('menu-open')){a.classList.remove('menu-open');return 1}return 0})()", r -> {
            if ("1".equals(r)) return;
            if (web.canGoBack()) web.goBack();
            else finish();
        });
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }
    @Override protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
}
