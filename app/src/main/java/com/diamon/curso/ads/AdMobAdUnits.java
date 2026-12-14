package com.diamon.curso.ads;

/**
 * Identificadores de Google AdMob para Flash SPI Tool en producción.
 *
 * <p>La app usa exclusivamente bloques reales de la cuenta
 * {@code pub-5141499161332805}; el App ID correspondiente se declara en el
 * manifiesto y el SDK se inicializa sin modo de prueba.
 */
public final class AdMobAdUnits {

    /** Banner adaptativo de Google AdMob. */
    public static final String BANNER = "ca-app-pub-5141499161332805/1518371626";
    /** Intersticial entre operaciones y visor HEX. */
    public static final String INTERSTITIAL = "ca-app-pub-5141499161332805/8275351662";
    /** Video bonificado del Pase Pro de 15 minutos. */
    public static final String REWARDED = "ca-app-pub-5141499161332805/9025351389";
    /** Tarjeta nativa de la pantalla principal. */
    public static final String NATIVE = "ca-app-pub-5141499161332805/6748236478";

    private AdMobAdUnits() {
    }
}
