package com.diamon.curso.ads;

import com.diamon.curso.BuildConfig;

/** Las compilaciones de prueba usan los bloques de demostración de Google. */
public final class AdMobAdUnits {

    /** Banner adaptativo de Google AdMob. */
    public static final String BANNER = BuildConfig.DEBUG
            ? "ca-app-pub-3940256099942544/9214589741" : "ca-app-pub-5141499161332805/1518371626";
    /** Intersticial entre operaciones y visor HEX. */
    public static final String INTERSTITIAL = BuildConfig.DEBUG
            ? "ca-app-pub-3940256099942544/1033173712" : "ca-app-pub-5141499161332805/8275351662";
    /** Video bonificado del Pase Pro de 15 minutos. */
    public static final String REWARDED = BuildConfig.DEBUG
            ? "ca-app-pub-3940256099942544/5224354917" : "ca-app-pub-5141499161332805/9025351389";
    /** Tarjeta nativa de la pantalla principal. */
    public static final String NATIVE = BuildConfig.DEBUG
            ? "ca-app-pub-3940256099942544/2247696110" : "ca-app-pub-5141499161332805/6748236478";

    private AdMobAdUnits() {
    }
}
