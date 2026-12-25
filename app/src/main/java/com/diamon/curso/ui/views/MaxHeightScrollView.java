package com.diamon.curso.ui.views;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * ScrollView con altura máxima adaptativa para paneles de controles.
 *
 * <p>Evita que en pantallas pequeñas, en horizontal (altura compacta &lt; 480 dp)
 * o con escalado de fuente grande, los controles desplacen a la terminal fuera
 * de la pantalla. En tablets con altura expandida permite más espacio al panel.
 * Funciona igual en API 24 y en API 37 porque se basa en las métricas actuales
 * de la ventana, no en APIs nuevas.</p>
 */
public class MaxHeightScrollView extends ScrollView {

    private float maxHeightFraction = 0.57f;

    public MaxHeightScrollView(Context context) {
        super(context);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setMaxHeightFraction(float fraction) {
        if (fraction > 0f && fraction <= 1f) {
            maxHeightFraction = fraction;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        int size = MeasureSpec.getSize(heightMeasureSpec);
        float density = getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        float screenHeightDp = getResources().getDisplayMetrics().heightPixels / density;
        float fraction = maxHeightFraction;
        if (screenHeightDp < 480f) {
            // Teléfono en horizontal: altura compacta (compact height).
            fraction = Math.min(fraction, 0.42f);
        } else if (screenHeightDp >= 900f) {
            // Tablet / pantalla expandida: más espacio para controles.
            fraction = Math.max(fraction, 0.60f);
        }
        int cap = Math.round(getResources().getDisplayMetrics().heightPixels * fraction);
        if (mode != MeasureSpec.UNSPECIFIED && size > 0) {
            cap = Math.min(cap, size);
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
    }
}
