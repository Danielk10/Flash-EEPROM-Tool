package com.diamon.curso.core;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import androidx.core.content.IntentCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.diamon.curso.R;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class UsbController {
    private static final String ACTION_USB_PERMISSION = "com.diamon.curso.USB_PERMISSION";
    public static final int DEFAULT_SERPROG_BAUD = 115200;
    private static int serprogBaud = DEFAULT_SERPROG_BAUD;

    public static int getSerprogBaud() {
        return serprogBaud;
    }

    public static void setSerprogBaud(int baud) {
        serprogBaud = (baud > 0) ? baud : DEFAULT_SERPROG_BAUD;
    }

    public interface Callback {
        void log(String message);
        void onDeviceConnected(String deviceName, int fd, String vidPid, boolean isRecognized, String autoProg);
        void onDeviceConnectionFailed(String deviceName);
        void onDeviceDisconnected();
    }

    /** Interfaz compatible con API 23+ para reemplazar java.util.function.Consumer (API 24+) */
    public interface OnProgrammerSelectedListener {
        void onSelected(String programmer);
    }

    private final Activity activity;
    private final UsbManager usbManager;
    private final Callback callback;

    private UsbDevice currentDevice;
    private UsbDeviceConnection currentConnection;
    private int currentFd = -1;
    private PtyBridge ptyBridge = null;
    private DeviceProfile currentDeviceProfile = null;
    private String currentDeviceInstanceKey = "";
    private long currentSessionGeneration = 0L;

    public static final Map<String, String> USB_AUTO_MAP;

    static {
        Map<String, String> map = new HashMap<>();

        // CH341A: solo el PID 0x5512 corresponde al modo SPI.
        // 0x5523 es CH341 en modo UART y no sirve para flashrom.
        map.put("1a86:5512", "ch341a_spi");

        // CH347T / CH347F.
        map.put("1a86:55db", "ch347_spi");
        map.put("1a86:55de", "ch347_spi");

        // FTDI: el nombre del programador no basta; hay que indicar el tipo
        // porque ft2232_spi usa FT4232H (0x6011) como PID por defecto.
        map.put("0403:6010", "ft2232_spi:type=2232H");
        map.put("0403:6011", "ft2232_spi:type=4232H");
        map.put("0403:6014", "ft2232_spi:type=232H");
        map.put("0403:6041", "ft2232_spi:type=4233H");
        map.put("0403:8a98", "ft2232_spi:type=tumpa");
        map.put("0403:8a99", "ft2232_spi:type=tumpalite");
        map.put("0403:bbe2", "ft2232_spi:type=kt-link");
        map.put("0403:cff8", "ft2232_spi:type=jtagkey");
        map.put("096c:1449", "ft2232_spi:type=picotap");
        map.put("1457:5118", "ft2232_spi:type=openmoko");
        map.put("15ba:0003", "ft2232_spi:type=arm-usb-ocd");
        map.put("15ba:0004", "ft2232_spi:type=arm-usb-tiny");
        map.put("15ba:002a", "ft2232_spi:type=arm-usb-tiny-h");
        map.put("15ba:002b", "ft2232_spi:type=arm-usb-ocd-h");
        map.put("18d1:5001", "ft2232_spi:type=google-servo");
        map.put("18d1:5002", "ft2232_spi:type=google-servo-v2-legacy");
        map.put("18d1:5003", "ft2232_spi:type=google-servo-v2");

        // ST-LINK V3 con bridge SPI. 0x374E (V3E Mini/MiniE) queda fuera
        // porque flashrom lo marca como BAD (no soporta el bridge).
        map.put("0483:374f", "stlinkv3_spi");
        map.put("0483:3753", "stlinkv3_spi");
        map.put("0483:3754", "stlinkv3_spi");

        // J-Link: libjaylink reconoce cualquier J-Link de SEGGER.
        map.put("1366:0101", "jlink_spi");
        map.put("1366:0105", "jlink_spi");
        map.put("1fc9:000c", "jlink_spi");

        map.put("04d8:0033", "pickit2_spi");
        map.put("09fb:6001", "usbblaster_spi");
        map.put("0483:dada", "dediprog");
        map.put("1443:0007", "digilent_spi");
        map.put("1209:c0ca", "dirtyjtag_spi");
        map.put("1209:c0cb", "dirtyjtag_spi"); // DirtyJTAG 2
        map.put("0955:cf11", "nv_sma_spi");

        // Serprog sobre adaptadores USB-serie (el firmware debe implementar serprog).
        map.put("2341:0043", "serprog"); // Arduino Uno R3
        map.put("2341:0001", "serprog"); // Arduino Uno
        map.put("2341:0042", "serprog"); // Arduino Mega 2560 R3
        map.put("2341:0010", "serprog"); // Arduino Mega 2560
        map.put("2341:8036", "serprog"); // Arduino Leonardo
        map.put("2341:8037", "serprog"); // Arduino Micro
        map.put("2341:003e", "serprog"); // Arduino Due Native USB
        map.put("1b4f:9205", "serprog"); // SparkFun Pro Micro 3.3V
        map.put("1b4f:9206", "serprog"); // SparkFun Pro Micro 5V
        map.put("16c0:0483", "serprog"); // Teensy
        map.put("03eb:2044", "serprog"); // Atmel LUFA
        map.put("1eaf:0004", "serprog"); // LeafLabs Maple
        map.put("0d28:0204", "serprog"); // ARM mbed
        map.put("0483:5740", "serprog"); // STM32 virtual COM port
        map.put("2e8a:0005", "serprog"); // Raspberry Pi Pico (MicroPython)
        map.put("2e8a:000a", "serprog"); // Raspberry Pi Pico SDK / Picoprobe
        // 2e8a:0003 corresponde al modo de arranque RP2040 BOOTSEL (registro USB de Raspberry Pi),
        // no a serprog. Se gestiona en CapabilityRegistry con el asistente de firmware.
        map.put("2e8a:0009", "serprog"); // Raspberry Pi Debug Probe CDC
        map.put("303a:1001", "serprog"); // Espressif ESP32-S3 / C3 / C6 USB-JTAG/Serial CDC
        map.put("303a:0002", "serprog"); // Espressif ESP32-S2 USB CDC
        map.put("1a86:7523", "serprog"); // CH340
        map.put("1a86:55d4", "serprog"); // CH9102F
        map.put("1a86:55d3", "serprog"); // CH343
        map.put("1a86:55d2", "serprog"); // CH342 dual UART
        map.put("1a86:e523", "serprog"); // CH340 alternate PID
        map.put("10c4:ea60", "serprog"); // CP2102 / CP2103
        map.put("10c4:ea61", "serprog"); // CP2104
        map.put("10c4:ea70", "serprog"); // CP2105
        map.put("10c4:ea71", "serprog"); // CP2108
        map.put("067b:2303", "serprog"); // PL2303
        map.put("067b:23a3", "serprog"); // PL2303GC
        map.put("067b:23b3", "serprog"); // PL2303GB
        map.put("067b:23c3", "serprog"); // PL2303GT
        map.put("067b:23d3", "serprog"); // PL2303GL
        map.put("067b:23e3", "serprog"); // PL2303GE
        map.put("067b:23f3", "serprog"); // PL2303GS
        map.put("067b:2323", "serprog"); // PL2303 variant
        map.put("067b:2304", "serprog"); // PL2303 variant

        USB_AUTO_MAP = Collections.unmodifiableMap(map);
    }

    /**
     * Programadores de flashrom que no se comunican por USB y, por tanto, no
     * aparecen en {@link #USB_AUTO_MAP} ni en device_filter.xml.
     *
     * <p>La app no debe exigir un dispositivo USB conectado para ejecutarlos:
     * flashrom accede directamente al bus PCI, a los nodos I2C/DDC, a MTD/SPI
     * de Linux o al puerto paralelo. El acceso real depende de que Android
     * exponga esos recursos (habitualmente requiere root o un kernel con los
     * controladores correspondientes).</p>
     */
    public static final Set<String> LOCAL_PROGRAMMERS;

    static {
        Set<String> local = new HashSet<>();
        // PCI: controladoras SATA/ATA, RAID, tarjetas NVIDIA y NIC Intel.
        local.add("asm106x");
        local.add("atavia");
        local.add("drkaiser");
        local.add("gfxnvidia");
        local.add("it8212");
        local.add("nicintel");
        local.add("nicintel_eeprom");
        local.add("nicintel_spi");
        local.add("ogp_spi");
        local.add("satasii");
        // I2C/DDC: hubs DisplayPort, LSPCON y controladoras de pantallas.
        local.add("mediatek_i2c_spi");
        local.add("mstarddc_spi");
        local.add("parade_lspcon");
        local.add("realtek_mst_i2c_spi");
        // Linux MTD/SPI y puerto paralelo (pony_spi).
        local.add("linux_mtd");
        local.add("linux_spi");
        local.add("pony_spi");
        LOCAL_PROGRAMMERS = Collections.unmodifiableSet(local);
    }

    /** True si el programador usa un bus local y no requiere un dispositivo USB. */
    public static boolean isLocalProgrammer(String prog) {
        if (prog == null) {
            return false;
        }
        String base = prog.trim();
        int cut = base.length();
        int colon = base.indexOf(':');
        int comma = base.indexOf(',');
        if (colon >= 0 && colon < cut) {
            cut = colon;
        }
        if (comma >= 0 && comma < cut) {
            cut = comma;
        }
        return LOCAL_PROGRAMMERS.contains(base.substring(0, cut));
    }

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (ACTION_USB_PERMISSION.equals(action)) {
                synchronized (this) {
                    UsbDevice device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                        if (device != null) {
                            connectToDevice(device);
                        }
                    } else {
                        callback.log(activity.getString(R.string.str_error) + ": " + activity.getString(R.string.str_usb_permission_denied));
                    }
                }
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                synchronized (this) {
                    UsbDevice device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
                    if (device != null && currentConnection != null) {
                        if (currentDevice == null || device.getDeviceId() == currentDevice.getDeviceId()) {
                            callback.log(activity.getString(R.string.str_usb_physically_disconnected));
                            disconnectDevice();
                        }
                    }
                }
            }
        }
    };

    public UsbController(Activity activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        this.usbManager = (UsbManager) activity.getSystemService(Context.USB_SERVICE);
    }

    public void registerReceiver() {
        IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        androidx.core.content.ContextCompat.registerReceiver(
                activity,
                usbReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        );
    }

    public void unregisterReceiver() {
        try {
            activity.unregisterReceiver(usbReceiver);
        } catch (Exception ignored) {}
    }

    public int getCurrentFd() {
        return currentFd;
    }

    public PtyBridge getPtyBridge() {
        return ptyBridge;
    }

    public UsbDevice getCurrentDevice() {
        return currentDevice;
    }

    public DeviceProfile getCurrentDeviceProfile() {
        return currentDeviceProfile;
    }

    public String getCurrentDeviceInstanceKey() {
        return currentDeviceInstanceKey;
    }

    public long getCurrentSessionGeneration() {
        return currentSessionGeneration;
    }

    public boolean isConnected() {
        return currentFd >= 0;
    }

    public static DeviceProfile resolveDeviceProfile(UsbDevice device) {
        if (device == null) return null;
        return CapabilityRegistry.resolveUsbDevice(
                device.getVendorId(),
                device.getProductId(),
                device.getProductName(),
                hasRaidenInterface(device));
    }

    public boolean isUsbHostSupported() {
        return usbManager != null;
    }

    public void searchAndRequestProgrammer(String currentProgrammer, OnProgrammerSelectedListener onProgrammerAutoSelected) {
        if (usbManager == null) {
            callback.log(activity.getString(R.string.str_error) + ": " + activity.getString(R.string.str_err_usb_host_not_supported));
            return;
        }
        Map<String, UsbDevice> devices = usbManager.getDeviceList();
        if (devices == null || devices.isEmpty()) {
            callback.log(activity.getString(R.string.str_error) + ": " + activity.getString(R.string.str_no_usb_detected));
            return;
        }

        List<UsbDevice> candidates = new ArrayList<>(devices.values());

        Collections.sort(candidates, new Comparator<UsbDevice>() {
            @Override
            public int compare(UsbDevice a, UsbDevice b) {
                int vid = Integer.compare(a.getVendorId(), b.getVendorId());
                if (vid != 0) return vid;
                int pid = Integer.compare(a.getProductId(), b.getProductId());
                if (pid != 0) return pid;
                return Integer.compare(a.getDeviceId(), b.getDeviceId());
            }
        });

        // Con un hub USB (varios dispositivos conectados, incluso del mismo VID/PID),
        // ofrecer siempre selección explícita por instancia para evitar ambigüedad.
        if (candidates.size() > 1) {
            CharSequence[] labels = new CharSequence[candidates.size()];
            for (int i = 0; i < candidates.size(); i++) {
                labels[i] = formatUsbDeviceLabel(candidates.get(i));
            }
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(activity.getString(R.string.str_select_usb_device))
                    .setItems(labels, (dialog, which) -> {
                        UsbDevice chosen = candidates.get(which);
                        String chosenAuto = resolveAutoProgrammer(chosen);
                        if (chosenAuto != null) {
                            onProgrammerAutoSelected.onSelected(chosenAuto);
                        }
                        requestUsbPermission(chosen);
                    })
                    .setNegativeButton(activity.getString(R.string.str_cancelar), null)
                    .show();
            return;
        }

        // Un único dispositivo conectado: auto-selección si está reconocido
        UsbDevice single = candidates.get(0);
        String key = String.format(Locale.US, "%04x:%04x", single.getVendorId(), single.getProductId());
        DeviceProfile profile = resolveDeviceProfile(single);
        String autoProg = resolveAutoProgrammer(single);
        if (autoProg != null) {
            onProgrammerAutoSelected.onSelected(autoProg);
            callback.log(activity.getString(R.string.str_auto_detect_recognized, key, autoProg));
            requestUsbPermission(single);
            return;
        }
        if (profile != null) {
            callback.log(activity.getString(R.string.str_auto_detect_recognized, key, profile.displayName));
            requestUsbPermission(single);
            return;
        }

        callback.log(activity.getString(R.string.str_usb_not_recognized));
        callback.log(activity.getString(R.string.str_known_devices));
        callback.log(activity.getString(R.string.str_can_connect_manually));
        requestUsbPermission(single);
    }

    public void requestUsbPermission(UsbDevice device) {
        if (usbManager == null) {
            callback.log(activity.getString(R.string.str_error) + ": " + activity.getString(R.string.str_err_usb_host_not_supported));
            return;
        }
        String deviceName = device.getProductName() == null ? activity.getString(R.string.str_usb_device) : device.getProductName();
        callback.log(activity.getString(R.string.str_device_detected_requesting, deviceName));
        callback.log(activity.getString(R.string.str_vid_pid_detected,
                String.format(Locale.US, "%04x:%04x", device.getVendorId(), device.getProductId())));

        if (usbManager.hasPermission(device)) {
            connectToDevice(device);
        } else {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            Intent intent = new Intent(ACTION_USB_PERMISSION);
            intent.setPackage(activity.getPackageName());
            PendingIntent permissionIntent = PendingIntent.getBroadcast(activity, 0, intent, flags);
            usbManager.requestPermission(device, permissionIntent);
        }
    }

    private String formatUsbDeviceLabel(UsbDevice device) {
        String productName = device.getProductName();
        if (productName == null || productName.trim().isEmpty()) {
            productName = activity.getString(R.string.str_usb_device);
        }
        String manufacturer = device.getManufacturerName();
        if (manufacturer == null || manufacturer.trim().isEmpty()) {
            manufacturer = activity.getString(R.string.str_unknown_manufacturer);
        }
        DeviceProfile profile = resolveDeviceProfile(device);
        String hint = profile != null ? " · " + profile.displayName : "";
        return productName + " (" + manufacturer + ")" + hint + "\nVID:PID "
                + String.format(Locale.US, "%04x:%04x", device.getVendorId(), device.getProductId())
                + " · ID #" + device.getDeviceId();
    }

    private static String resolveAutoProgrammer(UsbDevice device) {
        if (device == null) {
            return null;
        }
        return resolveAutoProgrammer(
                device.getVendorId(),
                device.getProductId(),
                device.getProductName(),
                hasRaidenInterface(device));
    }

    /**
     * Resuelve el programador a partir del VID/PID y, cuando el PID es ambiguo,
     * del nombre del producto. Es estático y sin dependencias de Android para
     * poder probarse en tests unitarios.
     */
    static String resolveAutoProgrammer(int vendorId, int productId, String productName,
            boolean hasRaidenInterface) {
        String name = productName == null ? "" : productName.toLowerCase(Locale.US);

        // Adaptadores USB-serie cuyo VID/PID es genérico: solo el nombre del
        // producto permite saber qué firmware/protocolo implementan.
        if (name.contains("spidriver")) {
            return "spidriver";
        }
        if (name.contains("bus pirate") || name.contains("buspirate")) {
            return "buspirate_spi";
        }
        if (name.contains("developerbox")) {
            return "developerbox";
        }

        // Variantes FT2232H que comparten VID/PID con el FT2232H genérico pero
        // necesitan un type= distinto por su cableado de GPIO.
        if (name.contains("busblaster") || name.contains("bus blaster")) {
            return "ft2232_spi:type=busblaster";
        }
        if (name.contains("flyswatter")) {
            return "ft2232_spi:type=flyswatter";
        }

        // Clones de Altera USB-Blaster basados en chips FTDI FT245/FT232 (VID 0x0403, PID 0x6001)
        if (name.contains("usb-blaster") || name.contains("usb blaster")) {
            return "usbblaster_spi";
        }

        // Firmwares serprog explícitos en adaptadores serie FTDI
        if (name.contains("serprog")) {
            return "serprog";
        }

        // FT230X / FT231X / FT234XD (0x0403:0x6015): adaptadores serie genéricos FTDI.
        // Si el nombre no coincidió con spidriver (evaluado arriba), opera como serprog.
        if (vendorId == 0x0403 && productId == 0x6015) {
            return "serprog";
        }

        // raiden_debug_spi no usa una tabla de PID: coincide con cualquier
        // dispositivo Google que exponga la interfaz vendor-specific 0xff/0x51.
        if (vendorId == 0x18d1 && hasRaidenInterface) {
            return "raiden_debug_spi";
        }

        String key = String.format(Locale.US, "%04x:%04x", vendorId, productId);
        String mapped = USB_AUTO_MAP.get(key);
        if (mapped != null) {
            return mapped;
        }

        // libjaylink reconoce cualquier J-Link de SEGGER, no solo los PID listados.
        if (vendorId == 0x1366 || (vendorId == 0x1fc9 && productId == 0x000c)) {
            return "jlink_spi";
        }
        return null;
    }

    private static boolean hasRaidenInterface(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            if (usbInterface != null
                    && usbInterface.getInterfaceClass() == 0xff
                    && usbInterface.getInterfaceSubclass() == 0x51) {
                return true;
            }
        }
        return false;
    }

    private void connectToDevice(UsbDevice device) {
        if (usbManager == null) {
            callback.log(activity.getString(R.string.str_error) + ": " + activity.getString(R.string.str_err_usb_host_not_supported));
            callback.onDeviceConnectionFailed(device.getProductName());
            return;
        }
        currentDevice = device;
        currentConnection = usbManager.openDevice(device);
        if (currentConnection == null) {
            currentDevice = null;
            callback.onDeviceConnectionFailed(device.getProductName());
            return;
        }

        currentFd = currentConnection.getFileDescriptor();
        String deviceName = device.getProductName() == null ? activity.getString(R.string.str_usb_device) : device.getProductName();
        String vidPid = String.format(Locale.US, "%04x:%04x", device.getVendorId(), device.getProductId());

        currentDeviceProfile = resolveDeviceProfile(device);
        currentDeviceInstanceKey = vidPid + "#" + device.getDeviceId() + "@"
                + (device.getDeviceName() != null ? device.getDeviceName() : "");
        currentSessionGeneration = OperationCoordinator.getInstance().onUsbConnected(currentDeviceInstanceKey);

        String autoProg = resolveAutoProgrammer(device);
        boolean isRecognized = autoProg != null || currentDeviceProfile != null;

        callback.onDeviceConnected(deviceName, currentFd, vidPid, isRecognized, autoProg);

        // Puentes serie genéricos (CH340, CP210x, FTDI, CDC, ESP): NO cambiar DTR/RTS
        // ni reiniciar la placa al conectar; esperar a la elección explícita de modo/operación.
        boolean deferSerialOpen = currentDeviceProfile != null
                && (currentDeviceProfile.requiresUserModeSelection || currentDeviceProfile.isBootloaderMode);
        if (!deferSerialOpen && needsPtyBridge(autoProg != null ? autoProg : "")) {
            closePtyBridge();
            callback.log(activity.getString(R.string.str_serial_programmer_detected));
            PtyBridge bridge = new PtyBridge();
            bridge.setLogCallback(msg -> callback.log(msg));
            if (bridge.open(activity, device, usbManager, currentConnection, serprogBaud)) {
                ptyBridge = bridge;
                callback.log(activity.getString(R.string.str_pty_bridge_active_format, ptyBridge.getSlavePath(), serprogBaud));
            } else {
                callback.log(activity.getString(R.string.str_warn_pty_start_failed));
            }
        }
    }

    public void closePtyBridge() {
        if (ptyBridge != null) {
            ptyBridge.close();
            ptyBridge = null;
        }
    }

    public void disconnectDevice() {
        closePtyBridge();
        if (currentConnection != null) {
            try {
                currentConnection.close();
            } catch (Exception ignored) {}
            currentConnection = null;
        }
        currentDevice = null;
        currentDeviceProfile = null;
        currentDeviceInstanceKey = "";
        currentSessionGeneration = OperationCoordinator.getInstance().onUsbDisconnected();
        currentFd = -1;
        callback.onDeviceDisconnected();
    }

    public static boolean needsPtyBridge(String prog) {
        if (prog == null) return false;
        String baseProg = prog.trim();
        int colon = baseProg.indexOf(':');
        if (colon > 0) {
            baseProg = baseProg.substring(0, colon);
        }
        return "serprog".equals(baseProg)
                || "buspirate_spi".equals(baseProg)
                || "spidriver".equals(baseProg);
    }

    /**
     * Asegura que el puente PTY / Socket esté activo si el programador lo requiere,
     * o cerrado si se trata de un programador USB directo. Evita conflictos de acceso
     * al dispositivo USB entre la emulación serie y libusb / ANDROID_USB_FD.
     */
    public boolean ensurePtyBridge(String prog) {
        if (!needsPtyBridge(prog)) {
            closePtyBridge();
            return true;
        }
        if (ptyBridge != null && ptyBridge.isOpen()) {
            return true;
        }
        if (currentDevice == null || currentConnection == null || usbManager == null) {
            return false;
        }
        closePtyBridge();
        callback.log(activity.getString(R.string.str_serial_programmer_detected));
        PtyBridge bridge = new PtyBridge();
        bridge.setLogCallback(msg -> callback.log(msg));
        if (bridge.open(activity, currentDevice, usbManager, currentConnection, serprogBaud)) {
            ptyBridge = bridge;
            callback.log(activity.getString(R.string.str_pty_bridge_active_format, ptyBridge.getSlavePath(), serprogBaud));
            return true;
        } else {
            callback.log(activity.getString(R.string.str_warn_pty_start_failed));
            return false;
        }
    }

    // ── Transporte serprog (Socket TCP local vs PTY) ──
    public static final String PREFS = "flashrom_prefs";
    public static final String KEY_SERPROG_TRANSPORT = "serprog_transport_mode";
    public static final String TRANSPORT_SOCKET = "socket";
    public static final String TRANSPORT_PTY = "pty";

    /**
     * True si para este programador debe usarse el Socket TCP local.
     * Sólo serprog lo soporta en flashrom (buspirate_spi/spidriver requieren dev=).
     */
    public boolean shouldUseSocketTransport(String prog) {
        if (!"serprog".equals(prog)) return false;
        String mode = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SERPROG_TRANSPORT, TRANSPORT_SOCKET);
        return TRANSPORT_SOCKET.equals(mode);
    }

    /**
     * Inicia el forwarding del puente con el transporte preferido para el programador.
     * El transporte queda fijado mientras dure la conexión USB.
     */
    public boolean startBridgeForwarding(String prog) {
        if (ptyBridge == null) return false;
        boolean ok = ptyBridge.startForwarding(shouldUseSocketTransport(prog));
        if (ok && "serprog".equals(prog) && ptyBridge.isSocketMode() != shouldUseSocketTransport(prog)) {
            callback.log("[INFO] Transporte activo: " + (ptyBridge.isSocketMode() ? "Socket TCP" : "PTY")
                    + " (el cambio de transporte se aplica al reconectar el programador)");
        }
        return ok;
    }

    public String buildPtyProgrammerParam(String programmer) {
        if (ptyBridge == null || !ptyBridge.isOpen())
            return programmer;
        if ("serprog".equals(programmer) && ptyBridge.isSocketMode()) {
            return "serprog:ip=127.0.0.1:" + ptyBridge.getSocketPort();
        }
        String devPath = ptyBridge.getSlavePath();
        if ("serprog".equals(programmer)) {
            return "serprog:dev=" + devPath + ":" + ptyBridge.getBaudRate();
        } else {
            return programmer + ":dev=" + devPath;
        }
    }
}
