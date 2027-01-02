package com.diamon.curso.ui.activities;

import com.diamon.curso.R;
import com.diamon.curso.utils.WindowInsetsHelper;

import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;

public class PolicyActivity extends AppCompatActivity {

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_policy);
        WindowInsetsHelper.apply(this, findViewById(R.id.policyRoot), 0);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.str_polticas_de_pri);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        webView = findViewById(R.id.webView);
        webView.setSaveEnabled(false);
        webView.setBackgroundColor(getColor(R.color.surface_dark));
        setupWebView();
    }

    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);

        webView.setWebViewClient(new WebViewClient());
        // URL base de PTC
        webView.loadUrl("https://todoandroid.42web.io/privacy-policy.html");
    }

    @Override
    public boolean onSupportNavigateUp() {
        getOnBackPressedDispatcher().onBackPressed();
        return true;
    }
}
