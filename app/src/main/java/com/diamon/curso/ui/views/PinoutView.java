package com.diamon.curso.ui.views;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.widget.ImageView;
import com.diamon.curso.R;

/**
 * PinoutView: dibuja diagramas de pinout de hardware usando
 * Canvas nativo de Android.
 */
public class PinoutView {

    // Paleta de colores del tema oscuro de la app
    private static final int COL_BG = 0xFF0B0F17;
    private static final int COL_PANEL = 0xFF182033;
    private static final int COL_BORDE = 0xFF2A3650;
    private static final int COL_LINEA = 0xFF4DA3FF;
    private static final int COL_TITULO = 0xFFE6EDF3;
    private static final int COL_LABEL = 0xFF94A3B8;
    private static final int COL_PIN_NUM = 0xFF26C6DA;
    private static final int COL_AVISO = 0xFFD29922;
    private static final int COL_VCC = 0xFFF85149;
    private static final int COL_GND = 0xFF5C6B80;
    private static final int COL_SPI = 0xFF3FB950;
    private static final int COL_CHIP = 0xFF0B3A66;

    private static final int W = 800;
    private static final int H = 550;
    
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public static void dibujarCH341A(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_ch341a_header));
        canvas.save();
        canvas.translate(-13, 4);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 100, new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, false);
        dibujarFlecha(canvas, 310, 200);
        dibujarTablaConexionGeneral(canvas, 360, 90,
                "Flash Chip", "CH341A SPI", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "1-CS", "2-MISO", "3-WP (VCC)", "4-GND", "5-MOSI", "6-CLK", "7-HOLD (VCC)", "8-VCC" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_ch341a_note));
        aplicar(bmp, target);
    }

    public static void dibujarSOIC8(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_soic8_header));
        canvas.save();
        canvas.translate(-13, 4);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 100, new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, false);
        dibujarFlecha(canvas, 310, 200);
        dibujarTablaConexion(canvas, 360, 90,
                ctx.getString(R.string.str_pinout_flash_to_ch341a), ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "1-CS", "2-MISO", "3-WP (VCC)", "4-GND", "5-MOSI", "6-CLK", "7-HOLD (VCC)", "8-VCC" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_soic8_note));
        aplicar(bmp, target);
    }

    public static void dibujarSPI(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_spi_bus));
        canvas.save();
        canvas.translate(-6, 14);
        canvas.scale(1.45f, 1.45f);
        dibujarBusSPI(ctx, canvas);
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_spi_note));
        aplicar(bmp, target);
    }

    public static void dibujarLPC(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_lpc_bus));
        canvas.save();
        canvas.translate(-6, 14);
        canvas.scale(1.45f, 1.45f);
        dibujarBusLPC(ctx, canvas);
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_lpc_note));
        aplicar(bmp, target);
    }

    public static void dibujarArduinoSerprog(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_arduino_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65, new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, false);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "Flash Chip", "Arduino UNO", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "Pin 10 (SS)", "Pin 12 (MISO)", "3.3V", "GND", "Pin 11 (MOSI)", "Pin 13 (SCK)", "3.3V",
                        "3.3V" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_arduino_note));
        aplicar(bmp, target);
    }

    public static void dibujarBusPirate(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_buspirate_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65, new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, false);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "Flash Chip", "Bus Pirate", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "CS", "MISO", "3.3V", "GND", "MOSI", "CLK", "3.3V", "3.3V (Vout)" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_buspirate_note));
        aplicar(bmp, target);
    }

    public static void dibujarSPIDriver(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_spidriver_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65, new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, false);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "Flash Chip", "SPIDriver", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "CS (A)", "MISO", "3.3V", "GND", "MOSI", "SCK", "3.3V", "3.3V" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_spidriver_note));
        aplicar(bmp, target);
    }

    public static void dibujarI2c24Cxx(Context ctx, ImageView target, boolean is24lc1025) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(is24lc1025
                ? R.string.str_pinout_24lc1025_header
                : R.string.str_pinout_i2c_24c_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        String pin3 = is24lc1025 ? "A2=VCC!" : "A2";
        dibujarChipSOIC8(canvas, 90, 65,
                new String[] { "A0", "A1", pin3, "GND", "SDA", "SCL", "WP", "VCC" }, true);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                is24lc1025 ? "24LC1025" : "24Cxx I2C",
                "CH341A / CH347",
                ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-A0", "2-A1", "3-A2", "4-GND", "5-SDA", "6-SCL", "7-WP", "8-VCC" },
                new String[] {
                        "GND (0x50)", "GND", is24lc1025 ? "VCC (REQUIRED!)" : "GND",
                        "GND", "SDA (+4.7k)", "SCL (+4.7k)", "GND (Write)", "3.3V / 5V"
                });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(is24lc1025
                ? R.string.str_pinout_24lc1025_note
                : R.string.str_pinout_i2c_24c_note));
        aplicar(bmp, target);
    }

    public static void dibujarFtdiMpsseI2c(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_ftdi_i2c_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65,
                new String[] { "A0", "A1", "A2", "GND", "SDA", "SCL", "WP", "VCC" }, true);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "24Cxx I2C", "FTDI MPSSE A/B", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-A0", "2-A1", "3-A2", "4-GND", "5-SDA", "6-SCL", "7-WP", "8-VCC" },
                new String[] { "GND", "GND", "GND (VCC 1025)", "GND", "AD1+AD2 (+4.7k)", "AD0 (+4.7k)", "GND", "3.3V" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_ftdi_i2c_note));
        aplicar(bmp, target);
    }

    public static void dibujarCh347(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_ch347_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65,
                new String[] { "CS", "DO", "WP", "GND", "DI", "CLK", "HOLD", "VCC" }, true);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "Flash / I2C", "CH347T/F", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-DO", "3-WP", "4-GND", "5-DI", "6-CLK", "7-HOLD", "8-VCC" },
                new String[] { "CS0 (SPI)", "MISO", "3.3V", "GND", "MOSI / SDA", "SCK / SCL", "3.3V", "3.3V" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_ch347_note));
        aplicar(bmp, target);
    }

    public static void dibujarMicrowire93C(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_microwire_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65,
                new String[] { "CS", "SK", "DI", "DO", "GND", "ORG", "NC", "VCC" }, true);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "93Cxx SOIC8", "CH341A / FTDI", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-CS", "2-SK", "3-DI", "4-DO", "5-GND", "6-ORG", "7-NC", "8-VCC" },
                new String[] { "CS (active H)", "CLK", "MOSI", "MISO", "GND", "GND=x8/VCC=x16", "NC", "3.3V/5V" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_microwire_note));
        aplicar(bmp, target);
    }

    public static void dibujarDataFlashAt45db(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_at45db_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarChipSOIC8(canvas, 90, 65,
                new String[] { "SI", "SCK", "RST#", "CS#", "WP#", "VCC", "GND", "SO" }, true);
        dibujarFlecha(canvas, 310, 165);
        dibujarTablaConexionGeneral(canvas, 360, 60,
                "AT45DB SOIC8", "SPI Adapter", ctx.getString(R.string.str_pinout_pin_chip),
                new String[] { "1-SI", "2-SCK", "3-RST#", "4-CS#", "5-WP#", "6-VCC", "7-GND", "8-SO" },
                new String[] { "MOSI", "CLK", "3.3V", "CS", "3.3V", "3.3V (Pin6!)", "GND (Pin7!)", "MISO (Pin8!)" });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_at45db_note));
        aplicar(bmp, target);
    }

    public static void dibujarAvrIcsp(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_avr_icsp_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarTablaConexionGeneral(canvas, 70, 60,
                "ICSP 6-Pin", "AVR MCU / USBasp", "Pin",
                new String[] { "1-MISO", "2-VCC", "3-SCK", "4-MOSI", "5-RESET#", "6-GND" },
                new String[] { "MISO (PB4)", "VCC (3.3V/5V)", "SCK (PB5)", "MOSI (PB3)", "RESET (PC6)", "GND" });
        dibujarNotaInterna(canvas, 340, 80, new String[] {
                "ICSP 2x3 HEADER",
                "[1 MISO] [2 VCC ]",
                "[3 SCK ] [4 MOSI]",
                "[5 RST ] [6 GND ]",
                "Pin 1 marked by dot",
                "Never modify fuses",
                "without backup!"
        });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_avr_icsp_note));
        aplicar(bmp, target);
    }

    public static void dibujarEspUart(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_esp_uart_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarTablaConexionGeneral(canvas, 70, 60,
                "USB-UART 3.3V", "ESP8266 / ESP32", "Signal",
                new String[] { "TX", "RX", "GND", "3.3V", "DTR", "RTS" },
                new String[] { "RXD0", "TXD0", "GND (common)", "3.3V ONLY!", "GPIO0 (BOOT)", "EN / RST" });
        dibujarNotaInterna(canvas, 340, 80, new String[] {
                "BOOTLOADER MODE:",
                "1. Hold BOOT (GPIO0=LOW)",
                "2. Tap EN / RESET",
                "3. Release BOOT",
                "Logic level: 3.3V ONLY",
                "No eFuse changes"
        });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_esp_uart_note));
        aplicar(bmp, target);
    }

    public static void dibujarMiniproZif(Context ctx, ImageView target) {
        Bitmap bmp = crearBitmap();
        Canvas canvas = new Canvas(bmp);
        dibujarHeaderPinout(canvas, ctx.getString(R.string.str_pinout_minipro_zif_header));
        canvas.save();
        canvas.translate(-20, 47);
        canvas.scale(1.45f, 1.45f);
        dibujarTablaConexionGeneral(canvas, 70, 60,
                "ZIF Socket", "Alignment Rule", "Check",
                new String[] { "Lever", "Pin 1", "Bottom", "Adapter", "T56 / T76", "Logic IC" },
                new String[] { "UP (top)", "Top-left notch UP", "Bottom-aligned", "Match package", "Needs algorithm.xml", "Use -T test mode" });
        dibujarNotaInterna(canvas, 340, 80, new String[] {
                "ZIF-40 / ZIF-48",
                "  [LEVER UP]",
                " 1 [o    ] 40",
                "   [CHIP ]",
                "20 [     ] 21",
                "Align chip to BOTTOM",
                "for <40 pin DIPs!"
        });
        canvas.restore();
        dibujarNota(canvas, ctx.getString(R.string.str_pinout_minipro_zif_note));
        aplicar(bmp, target);
    }

    private static void dibujarNotaInterna(Canvas g, float x, float y, String[] lines) {
        float w = 210;
        float h = 24 + lines.length * 22;
        dibujarRectangulo(g, x, y, w, h, COL_PANEL);
        bordes(g, x, y, w, h, COL_BORDE);
        for (int i = 0; i < lines.length; i++) {
            configurarTexto(i == 0 ? 11f : 9.5f, i == 0);
            int col = (i == 0) ? COL_PIN_NUM : (lines[i].contains("ONLY") || lines[i].contains("!") ? COL_AVISO : COL_TITULO);
            dibujarTexto(g, lines[i], x + 10, y + 20 + i * 22, col);
        }
    }

    // ────────── Helpers de dibujo ────────────────────────────────────────────

    private static Bitmap crearBitmap() {
        return Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    }

    private static void dibujarHeaderPinout(Canvas g, String titulo) {
        g.drawColor(COL_BG);
        dibujarRectangulo(g, 0, 0, W, 36, 0xFF0B3A66);
        configurarTexto(15f, true);
        dibujarTexto(g, titulo, 12, 24, COL_TITULO);
        dibujarLinea(g, 0, 36, W, 36, COL_BORDE);
    }

    private static void dibujarNota(Canvas g, String nota) {
        dibujarRectangulo(g, 0, H - 30, W, 30, 0xFF090D14);
        dibujarLinea(g, 0, H - 30, W, H - 30, COL_AVISO);
        configurarTexto(11f, false);
        dibujarTexto(g, nota, 8, H - 11, COL_AVISO);
    }

    private static void dibujarChipSOIC8(Canvas g, float x, float y,
            String[] pines, boolean conPunto) {
        float CW = 100, CH = 180;
        float pinW = 22, pinH = 16, gap = (CH - 4 * pinH) / 5f;

        dibujarRectangulo(g, x, y, CW, CH, COL_CHIP);
        bordes(g, x, y, CW, CH, COL_BORDE);

        dibujarLinea(g, x + CW / 2 - 14, y, x + CW / 2 + 14, y, 0xFF4DA3FF);

        if (conPunto) {
            paint.setColor(0xFFFFFFFF);
            paint.setStyle(Paint.Style.FILL);
            g.drawRect(x + 6, y + 10, x + 10, y + 14, paint);
        }

        configurarTexto(11f, true);
        dibujarTexto(g, "SOIC8", x + 24, y + CH / 2 + 5, 0xFF4DA3FF);

        for (int i = 0; i < 4; i++) {
            float py = y + gap + i * (pinH + gap);

            dibujarRectangulo(g, x - pinW, py, pinW - 2, pinH - 2, COL_PANEL);
            dibujarLinea(g, x - pinW, py, x, py, COL_LINEA);
            dibujarLinea(g, x - pinW, py + pinH, x, py + pinH, COL_LINEA);
            dibujarLinea(g, x - pinW, py, x - pinW, py + pinH, COL_LINEA);
            configurarTexto(10f, false);
            dibujarTexto(g, String.valueOf(i + 1), x - pinW + 2, py + pinH - 3, COL_PIN_NUM);
            configurarTexto(9f, false);
            int col = colorPin(pines[i]);
            dibujarTexto(g, pines[i], x - pinW - 38, py + pinH - 3, col);

            int ri = 7 - i;
            float prx = x + CW + 2;
            dibujarRectangulo(g, prx, py, pinW - 2, pinH - 2, COL_PANEL);
            dibujarLinea(g, prx, py, prx + pinW, py, COL_LINEA);
            dibujarLinea(g, prx, py + pinH, prx + pinW, py + pinH, COL_LINEA);
            dibujarLinea(g, prx + pinW, py, prx + pinW, py + pinH, COL_LINEA);
            configurarTexto(10f, false);
            dibujarTexto(g, String.valueOf(ri + 1), prx + 2, py + pinH - 3, COL_PIN_NUM);
            configurarTexto(9f, false);
            int colR = colorPin(pines[ri]);
            dibujarTexto(g, pines[ri], prx + pinW + 4, py + pinH - 3, colR);
        }
    }

    private static void dibujarBusSPI(Context ctx, Canvas g) {
        float mx = 60, sy = 70, bW = 140, bH = 160;

        dibujarRectangulo(g, mx, sy, bW, bH, COL_CHIP);
        bordes(g, mx, sy, bW, bH, COL_BORDE);
        configurarTexto(12f, true);
        dibujarTexto(g, "MASTER", mx + 30, sy + 20, COL_TITULO);
        configurarTexto(10f, false);
        dibujarTexto(g, "CH341A", mx + 35, sy + 35, COL_LABEL);

        float sx = 400;
        dibujarRectangulo(g, sx, sy, bW, bH, 0xFF12261A);
        bordes(g, sx, sy, bW, bH, COL_BORDE);
        configurarTexto(12f, true);
        dibujarTexto(g, "SLAVE", sx + 35, sy + 20, COL_TITULO);
        configurarTexto(10f, false);
        dibujarTexto(g, "Flash Chip", sx + 28, sy + 35, COL_LABEL);

        String[] sigs = { "MOSI", "MISO", "CLK", "CS" };
        boolean[] esEntrada = { true, false, true, true };
        int[] cols = { COL_SPI, 0xFF26C6DA, 0xFFD29922, 0xFFCE93D8 };
        float yBase = sy + 60;
        float lineX1 = mx + bW, lineX2 = sx;
        float midX = (lineX1 + lineX2) / 2f;

        configurarTexto(10f, false);
        for (int i = 0; i < 4; i++) {
            float fy = yBase + i * 26;
            dibujarLinea(g, lineX1, fy, lineX2, fy, cols[i]);
            if (esEntrada[i]) {
                flecha(g, midX - 6, fy, midX + 8, fy, cols[i]);
            } else {
                flecha(g, midX + 6, fy, midX - 8, fy, cols[i]);
            }
            float offset = 15;
            if ("MISO".equals(sigs[i]) || "MOSI".equals(sigs[i])) offset = 18;
            dibujarTexto(g, sigs[i], midX - offset, fy - 4, cols[i]);
            dibujarTexto(g, sigs[i], mx + bW - 38, fy + 4, cols[i]);
            String slaveLabel = esEntrada[i] ? "→" + sigs[i] : sigs[i] + "→";
            dibujarTexto(g, slaveLabel, sx + 4, fy + 4, cols[i]);
        }

        configurarTexto(10f, false);
        dibujarTexto(g, "MOSI = Master Out Slave In", 20, sy + bH + 22, COL_LABEL);
        dibujarTexto(g, "MISO = Master In Slave Out", 20, sy + bH + 36, COL_LABEL);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_clock_desc), 20, sy + bH + 50, COL_LABEL);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_cs_desc), 310, sy + bH + 22, COL_LABEL);
    }

    private static void dibujarBusLPC(Context ctx, Canvas g) {
        float mx = 60, sy = 70, bW = 140, bH = 160;

        dibujarRectangulo(g, mx, sy, bW, bH, COL_CHIP);
        bordes(g, mx, sy, bW, bH, COL_BORDE);
        configurarTexto(12f, true);
        dibujarTexto(g, "HOST / CPU", mx + 20, sy + 20, COL_TITULO);
        configurarTexto(10f, false);
        dibujarTexto(g, "Southbridge", mx + 22, sy + 35, COL_LABEL);

        float sx = 400;
        dibujarRectangulo(g, sx, sy, bW, bH, 0xFF12261A);
        bordes(g, sx, sy, bW, bH, COL_BORDE);
        configurarTexto(12f, true);
        dibujarTexto(g, "BIOS CHIP", sx + 25, sy + 20, COL_TITULO);
        configurarTexto(10f, false);
        dibujarTexto(g, "LPC / FWH", sx + 32, sy + 35, COL_LABEL);

        String[] sigs = { "LAD0-LAD3", "LFRAME#", "LCLK", "LRESET#" };
        int[] cols = { 0xFF26C6DA, 0xFFCE93D8, 0xFFD29922, COL_AVISO };
        float yBase = sy + 60;
        float lineX1 = mx + bW, lineX2 = sx;
        float midX = (lineX1 + lineX2) / 2f;

        configurarTexto(10f, false);
        for (int i = 0; i < 4; i++) {
            float fy = yBase + i * 26;
            dibujarLinea(g, lineX1, fy, lineX2, fy, cols[i]);
            if (i == 0) {
                flecha(g, midX - 6, fy, midX + 8, fy, cols[i]);
                flecha(g, midX + 6, fy, midX - 8, fy, cols[i]);
            } else {
                flecha(g, midX - 6, fy, midX + 8, fy, cols[i]);
            }
            float offset = 15;
            if (i == 0) offset = 35;
            else if (i == 1) offset = 28;
            else if (i == 3) offset = 28;
            dibujarTexto(g, sigs[i], midX - offset, fy - 4, cols[i]);
            dibujarTexto(g, sigs[i], mx + bW - 45, fy + 4, cols[i]);
            dibujarTexto(g, sigs[i], sx + 4, fy + 4, cols[i]);
        }

        configurarTexto(10f, false);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_lpc_desc_lad), 20, sy + bH + 22, COL_LABEL);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_lpc_desc_frame), 20, sy + bH + 36, COL_LABEL);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_lpc_desc_clk), 20, sy + bH + 50, COL_LABEL);
        dibujarTexto(g, ctx.getString(R.string.str_pinout_lpc_desc_fwh), 20, sy + bH + 64, 0xFF4DA3FF);
    }

    private static void dibujarTablaConexion(Canvas g, float x, float y,
            String label, String pinChipLabel,
            String[] col1, String[] col2) {
        float rowH = 22, col1W = 80, col2W = 100;
        configurarTexto(11f, true);
        dibujarTexto(g, label, x, y - 6, COL_LABEL);
        dibujarRectangulo(g, x, y, col1W + col2W, rowH, 0xFF0B3A66);
        dibujarTexto(g, pinChipLabel, x + 4, y + 15, COL_TITULO);
        dibujarTexto(g, "CH341A", x + col1W + 4, y + 15, COL_TITULO);
        for (int i = 0; i < col1.length; i++) {
            float ry = y + (i + 1) * rowH;
            int bg = (i % 2 == 0) ? COL_PANEL : COL_BG;
            dibujarRectangulo(g, x, ry, col1W + col2W, rowH, bg);
            configurarTexto(10f, false);
            dibujarTexto(g, col1[i], x + 4, ry + 15, COL_PIN_NUM);
            dibujarTexto(g, col2[i], x + col1W + 4, ry + 15, colorPin(col2[i]));
        }
    }

    private static void dibujarTablaConexionGeneral(Canvas g, float x, float y,
            String headerLeft, String headerRight, String pinChipLabel,
            String[] col1, String[] col2) {
        float rowH = 22, col1W = 80, col2W = 110;
        configurarTexto(11f, true);
        dibujarTexto(g, headerLeft + " → " + headerRight, x, y - 6, COL_LABEL);
        dibujarRectangulo(g, x, y, col1W + col2W, rowH, 0xFF0B3A66);
        dibujarTexto(g, pinChipLabel, x + 4, y + 15, COL_TITULO);
        dibujarTexto(g, headerRight, x + col1W + 4, y + 15, COL_TITULO);
        for (int i = 0; i < col1.length; i++) {
            float ry = y + (i + 1) * rowH;
            int bg = (i % 2 == 0) ? COL_PANEL : COL_BG;
            dibujarRectangulo(g, x, ry, col1W + col2W, rowH, bg);
            configurarTexto(10f, false);
            dibujarTexto(g, col1[i], x + 4, ry + 15, COL_PIN_NUM);
            dibujarTexto(g, col2[i], x + col1W + 4, ry + 15, colorPin(col2[i]));
        }
    }

    private static void dibujarFlecha(Canvas g, float x, float y) {
        dibujarLinea(g, x, y - 16, x + 28, y, 0xFF94A3B8);
        dibujarLinea(g, x, y + 16, x + 28, y, 0xFF94A3B8);
        dibujarLinea(g, x + 28, y, x + 28, y, 0xFF94A3B8);
    }

    // ────────── Utilidades ───────────────────────────────────────────────────

    private static void configurarTexto(float size, boolean negrita) {
        paint.setTextSize(size * 1.5f); // Ajuste proporcional
        paint.setTypeface(negrita ? Typeface.DEFAULT_BOLD : Typeface.MONOSPACE);
    }

    private static void dibujarTexto(Canvas c, String text, float x, float y, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        c.drawText(text, x, y, paint);
    }

    private static void dibujarRectangulo(Canvas c, float x, float y, float w, float h, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        c.drawRect(x, y, x + w, y + h, paint);
    }

    private static void dibujarLinea(Canvas c, float x1, float y1, float x2, float y2, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    private static void bordes(Canvas g, float x, float y, float w, float h, int color) {
        dibujarLinea(g, x, y, x + w, y, color);
        dibujarLinea(g, x + w, y, x + w, y + h, color);
        dibujarLinea(g, x, y + h, x + w, y + h, color);
        dibujarLinea(g, x, y, x, y + h, color);
    }

    private static void flecha(Canvas g, float x1, float y, float x2, float y2, int color) {
        dibujarLinea(g, x1, y, x2, y2, color);
        float dx = x2 - x1;
        float sign = dx > 0 ? 1f : -1f;
        dibujarLinea(g, x2, y2, x2 - sign * 7, y2 - 5, color);
        dibujarLinea(g, x2, y2, x2 - sign * 7, y2 + 5, color);
    }

    private static int colorPin(String pin) {
        if (pin == null)
            return COL_LABEL;
        String p = pin.toUpperCase(java.util.Locale.ROOT);
        if (p.contains("VCC") || p.contains("3.3"))
            return COL_VCC;
        if (p.contains("GND"))
            return COL_GND;
        if (p.contains("MOSI") || p.contains("DI"))
            return COL_SPI;
        if (p.contains("MISO") || p.contains("DO"))
            return 0xFF26C6DA;
        if (p.contains("CLK") || p.contains("SCK"))
            return 0xFFD29922;
        if (p.contains("CS"))
            return 0xFFCE93D8;
        if (p.contains("WP"))
            return COL_AVISO;
        if (p.contains("HOLD"))
            return 0xFF94A3B8;
        if (p.contains("SDA"))
            return 0xFF26C6DA;
        if (p.contains("SCL"))
            return 0xFFD29922;
        return COL_LABEL;
    }

    private static void aplicar(Bitmap bmp, ImageView target) {
        target.setImageBitmap(bmp);
        target.setScaleType(ImageView.ScaleType.FIT_CENTER);
    }
}
