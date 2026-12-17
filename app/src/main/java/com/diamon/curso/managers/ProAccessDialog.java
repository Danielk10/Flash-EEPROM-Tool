package com.diamon.curso.managers;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.diamon.curso.R;
import com.diamon.curso.ads.MostrarPublicidad;
import com.diamon.curso.ads.Publicidad;
import com.diamon.curso.billing.BillingManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Diálogo modal para la suite Flash SPI Tool Pro.
 * Ofrece acceso a las herramientas técnicas avanzadas y eliminación total de publicidad mediante:
 * 1. Ver un video recompensado de AdMob para activar el Pase Libre de 15 Minutos.
 * 2. Compra In-App Permanente mediante Google Play Billing.
 */
public class ProAccessDialog {

    public interface OnProUnlockedListener {
        void onProUnlocked();
    }

    public static void show(
            @NonNull Activity activity,
            @Nullable MostrarPublicidad publicidad,
            @Nullable BillingManager billingManager,
            @NonNull ProPassManager proPassManager,
            @Nullable Runnable onProUnlocked) {

        show(activity, (Publicidad) publicidad, billingManager, proPassManager, onProUnlocked);
    }

    public static void show(
            @NonNull Activity activity,
            @Nullable Publicidad publicidad,
            @Nullable BillingManager billingManager,
            @NonNull ProPassManager proPassManager,
            @Nullable Runnable onProUnlocked) {

        if (activity.isFinishing() || activity.isDestroyed()) return;

        if (billingManager != null && billingManager.isProPurchased()) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(activity.getString(R.string.pro_permanent_active_title))
                    .setMessage(activity.getString(R.string.pro_permanent_active_desc))
                    .setPositiveButton(R.string.str_ok, null)
                    .show();
            if (onProUnlocked != null) {
                onProUnlocked.run();
            }
            return;
        }

        if (billingManager != null && !billingManager.isProductAvailable()) {
            billingManager.queryProducts();
        }

        // Calentar el rewarded mientras el usuario lee el diálogo. Si no está
        // listo al pulsar el botón, se mostrará en cuanto termine de cargar.
        if (publicidad != null) {
            publicidad.cargarRewardedAd();
        }

        final int colorBg = activity.getColor(R.color.surface_dark);
        final int colorCard = activity.getColor(R.color.surface_card);
        final int colorStroke = activity.getColor(R.color.stroke_subtle);
        final int colorAccent = activity.getColor(R.color.secondary);
        final int colorGold = activity.getColor(R.color.warning);
        final int colorTextPrimary = activity.getColor(R.color.text_primary);
        final int colorTextSecondary = activity.getColor(R.color.text_secondary);
        final int colorCheck = activity.getColor(R.color.success);
        final int colorOnAccent = activity.getColor(R.color.text_on_accent);
        final int colorBlue = 0xFF1F6FEB;

        float density = activity.getResources().getDisplayMetrics().density;

        ScrollView scrollView = new ScrollView(activity);
        LinearLayout rootLayout = new LinearLayout(activity);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(20, density), dp(20, density), dp(20, density), dp(16, density));
        rootLayout.setBackgroundColor(colorBg);

        String appName = activity.getString(R.string.app_name);

        TextView titleView = new TextView(activity);
        titleView.setText(activity.getString(R.string.pro_access_title, appName));
        titleView.setTextSize(22);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setTextColor(colorAccent);
        titleView.setGravity(Gravity.CENTER);
        rootLayout.addView(titleView);

        TextView subtitleView = new TextView(activity);
        subtitleView.setText(activity.getString(R.string.pro_access_subtitle, appName));
        subtitleView.setTextSize(13);
        subtitleView.setTextColor(colorTextSecondary);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setLineSpacing(0, 1.15f);
        subtitleView.setPadding(0, dp(6, density), 0, dp(16, density));
        rootLayout.addView(subtitleView);

        LinearLayout cardLayout = new LinearLayout(activity);
        cardLayout.setOrientation(LinearLayout.VERTICAL);
        cardLayout.setPadding(dp(16, density), dp(14, density), dp(16, density), dp(14, density));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(colorCard);
        cardBg.setCornerRadius(dp(12, density));
        cardBg.setStroke(Math.max(1, dp(1, density)), colorStroke);
        cardLayout.setBackground(cardBg);

        String[] features = new String[]{
                activity.getString(R.string.pro_feature_antibrick_vault),
                activity.getString(R.string.pro_feature_crypto_checker),
                activity.getString(R.string.pro_feature_sha256_compare),
                activity.getString(R.string.pro_feature_live_hex_editor),
                activity.getString(R.string.pro_feature_intel_gbe_mac),
                activity.getString(R.string.pro_feature_msdm_extractor),
                activity.getString(R.string.pro_feature_spi_registers),
                activity.getString(R.string.pro_feature_quad_enable),
                activity.getString(R.string.pro_feature_zero_ads)
        };

        for (String feat : features) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(5, density), 0, dp(5, density));

            TextView checkView = new TextView(activity);
            checkView.setText("✓");
            checkView.setTextSize(14);
            checkView.setTypeface(null, Typeface.BOLD);
            checkView.setTextColor(colorCheck);
            checkView.setPadding(0, 0, dp(10, density), 0);

            TextView featView = new TextView(activity);
            featView.setText(feat);
            featView.setTextSize(13);
            featView.setTextColor(colorTextPrimary);
            featView.setLineSpacing(0, 1.15f);
            featView.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.addView(checkView);
            row.addView(featView);
            cardLayout.addView(row);
        }
        rootLayout.addView(cardLayout);

        View spacer = new View(activity);
        spacer.setMinimumHeight(dp(16, density));
        rootLayout.addView(spacer);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(scrollView)
                .create();

        MaterialButton btnRewarded = new MaterialButton(activity);
        btnRewarded.setText(activity.getString(R.string.pro_btn_watch_rewarded_video));
        btnRewarded.setTextSize(14);
        btnRewarded.setTypeface(null, Typeface.BOLD);
        btnRewarded.setAllCaps(false);
        btnRewarded.setTextColor(Color.WHITE);
        btnRewarded.setBackgroundTintList(android.content.res.ColorStateList.valueOf(colorBlue));
        btnRewarded.setCornerRadius(dp(9, density));
        btnRewarded.setInsetTop(0);
        btnRewarded.setInsetBottom(0);
        btnRewarded.setMinHeight(dp(48, density));

        btnRewarded.setOnClickListener(v -> {
            if (publicidad == null) {
                Toast.makeText(activity, activity.getString(R.string.pro_ads_not_available), Toast.LENGTH_SHORT).show();
                return;
            }

            // Evita doble pulsación y muestra estado de carga si aún no está listo.
            btnRewarded.setEnabled(false);
            if (!publicidad.isRewardedAdLoaded()) {
                btnRewarded.setText(activity.getString(R.string.pro_loading_rewarded_video));
            }

            publicidad.mostrarRewardedAd(activity, () -> {
                proPassManager.activarPasePro();
                publicidad.ocultarBanner();
                Toast.makeText(activity, activity.getString(R.string.pro_pass_activated_toast, appName), Toast.LENGTH_LONG).show();
                if (onProUnlocked != null) {
                    onProUnlocked.run();
                }
                dialog.dismiss();
            }, () -> {
                // Cerrado sin recompensa o fallo de carga: restaurar el botón.
                btnRewarded.setEnabled(true);
                btnRewarded.setText(activity.getString(R.string.pro_btn_watch_rewarded_video));
            });
        });
        LinearLayout.LayoutParams rewardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rootLayout.addView(btnRewarded, rewardLp);

        View btnSpacer = new View(activity);
        btnSpacer.setMinimumHeight(dp(10, density));
        rootLayout.addView(btnSpacer);

        MaterialButton btnBuyPro = new MaterialButton(activity);
        String priceText = (billingManager != null && billingManager.getFormattedPrice() != null)
                ? " - " + billingManager.getFormattedPrice()
                : " - " + activity.getString(R.string.pro_price_fallback);
        btnBuyPro.setText(activity.getString(R.string.pro_btn_buy_permanent, appName, priceText));
        btnBuyPro.setTextSize(14);
        btnBuyPro.setTypeface(null, Typeface.BOLD);
        btnBuyPro.setAllCaps(false);
        btnBuyPro.setTextColor(colorOnAccent);
        btnBuyPro.setBackgroundTintList(android.content.res.ColorStateList.valueOf(colorGold));
        btnBuyPro.setCornerRadius(dp(9, density));
        btnBuyPro.setInsetTop(0);
        btnBuyPro.setInsetBottom(0);
        btnBuyPro.setMinHeight(dp(48, density));

        btnBuyPro.setOnClickListener(v -> {
            if (billingManager != null) {
                if (!billingManager.isProductAvailable()) {
                    billingManager.queryProducts();
                    Toast.makeText(activity, activity.getString(R.string.pro_billing_not_available), Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean launched = billingManager.launchPurchaseFlow(activity);
                if (launched) {
                    if (onProUnlocked != null) {
                        billingManager.addPurchaseSuccessCallback(() -> {
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                dialog.dismiss();
                                onProUnlocked.run();
                            }
                        });
                    }
                    dialog.dismiss();
                } else {
                    int messageRes = billingManager.isPlayInstallAvailable()
                            ? R.string.pro_billing_not_available
                            : R.string.str_billing_not_play_install;
                    Toast.makeText(activity, activity.getString(messageRes), Toast.LENGTH_LONG).show();
                }
            } else {
                Toast.makeText(activity, activity.getString(R.string.pro_billing_not_available), Toast.LENGTH_SHORT).show();
            }
        });
        rootLayout.addView(btnBuyPro, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        MaterialButton btnCancel = new MaterialButton(activity);
        btnCancel.setText(activity.getString(R.string.str_cancelar));
        btnCancel.setTextSize(13);
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(colorTextSecondary);
        btnCancel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        btnCancel.setElevation(0);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        rootLayout.addView(btnCancel);

        scrollView.addView(rootLayout);
        dialog.show();
    }

    private static int dp(int dp, float density) {
        return Math.round(dp * density);
    }
}
