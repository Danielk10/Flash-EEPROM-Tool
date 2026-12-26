package com.diamon.curso.core;

import com.diamon.curso.R;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbRequest;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import com.hoho.android.usbserial.driver.FtdiSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * PtyBridge: Puente entre el pseudo-terminal (PTY) que usa flashrom (-p
 * serprog:dev=/dev/pts/N)
 * y el dispositivo USB-Serial real (Arduino con firmware serprog) via
 * usb-serial-for-android.
 *
 * Arquitectura:
 * flashrom <-> /dev/pts/N (slave PTY)
 * ↕ (ParcelFileDescriptor del master PTY)
 * PtyBridge (2 hilos de forwarding)
 * ↕
 * UsbSerialPort (usb-serial-for-android)
 * ↕
 * [Arduino con firmware serprog]
 *
 * Desde la migración a motor nativo (ver tag git "legacy-java-pty-bridge" para
 * la versión 100% Java), el forwarding lo realizan dos hilos C++ en
 * usb_bridge.cpp que hablan directamente con el endpoint bulk vía usbfs.
 * Java sólo abre/configura el puerto (baudios, DTR/RTS, handshake, purge) y
 * luego entrega los descriptores. Transportes disponibles hacia flashrom:
 *
 *   • Socket TCP local: flashrom -p serprog:ip=127.0.0.1:PUERTO (sólo serprog)
 *   • PTY clásico:      flashrom -p serprog:dev=/dev/pts/N:BAUD
 *
 * Si el motor nativo no pudiera arrancar, se recurre automáticamente a los
 * hilos Java originales sobre el PTY (modo de compatibilidad).
 */
public class PtyBridge {

    private static final String TAG = "PtyBridge";
    private static final int USB_TIMEOUT_MS = 50;
    private static final int BUFFER_SIZE = 4096;
    /** Fase HELLO: firmware nuevo con versión y capacidades. */
    private static final int HELLO_PHASE_MS = 3000;
    /** Reintento del handshake mientras el firmware arranca o se resetea. */
    private static final int HANDSHAKE_RETRY_MS = 250;
    private static final int HANDSHAKE_READ_TIMEOUT_MS = 50;
    /** Cuántos bytes iniciales loggear en hex para diagnóstico */
    private static final int DEBUG_HEX_LIMIT = 32;

    private android.hardware.usb.UsbEndpoint endpointIn = null;
    private android.hardware.usb.UsbEndpoint endpointOut = null;
    /** FTDI antepone 2 bytes de estado a cada paquete IN que el motor nativo debe descartar. */
    private boolean isFtdi = false;

    /** Callback para enviar logs al UI de la app (no sólo logcat) */
    public interface LogCallback {
        void onLog(String message);
    }

    // Cargado desde native-lib.cpp (mismo .so que el resto de la app)
    static {
        System.loadLibrary("curso");
    }

    // JNI: retorna [masterFdAsString, slavePath] o null si falla
    public static native String[] createPty();

    // JNI: cierra el master FD nativo
    public static native void closeFd(int fd);

    // JNI: test round-trip completo a través del PTY slave (como flashrom)
    public static native String nativeTestRoundTrip(String slavePath);

    // JNI: escribe bytes directamente en un FD nativo (retorna bytes escritos o -1)
    public static native int writeFd(int fd, byte[] data, int len);

    // JNI: lee bytes directamente de un FD nativo con timeout (retorna bytes leídos, 0 timeout, -1 error)
    public static native int readFd(int fd, byte[] data, int timeoutMs);

    // ── Motor nativo (usb_bridge.cpp) ──
    // JNI: crea un servidor TCP en 127.0.0.1:puerto_efímero → [listenFd, puerto] o null
    private static native int[] createLoopbackServer();

    // JNI: arranca los hilos nativos. Exactamente uno de ptyFd/listenFd debe ser >= 0.
    // Retorna un handle opaco (> 0) o 0 si falla.
    private static native long nativeBridgeStart(int usbFd, int epIn, int epOut, int inPacket,
                                                 int ptyFd, int listenFd, boolean ftdi);

    // JNI: detiene los hilos nativos (no cierra el FD USB ni el master PTY)
    private static native void nativeBridgeStop(long handle);

    // JNI: false si los hilos nativos terminaron (p. ej. desconexión USB)
    private static native boolean nativeBridgeIsRunning(long handle);

    // JNI: [usbRx, usbTx, rxXfers, txXfers, usbErr, commErr, clients, dropped, deviceGone]
    private static native long[] nativeBridgeStats(long handle);

    // JNI: último error registrado por el motor nativo
    private static native String nativeBridgeLastError(long handle);

    // -------- Estado --------
    private int masterFd = -1;
    private int dummySlaveFd = -1;
    private String slavePath = null;
    private volatile UsbSerialPort usbPort = null;
    private volatile UsbDeviceConnection usbConnection = null;
    private ParcelFileDescriptor masterPfd = null;
    private volatile boolean running = false;
    private Thread threadMasterToUsb = null;
    private Thread threadUsbToMaster = null;
    private volatile boolean masterToUsbReady = false;
    private volatile boolean usbToMasterReady = false;
    private int baudRate = 57600;
    private LogCallback logCallback = null;
    private android.content.Context context = null;

    // Estado del motor nativo / transporte
    private volatile long nativeHandle = 0;
    private volatile boolean socketMode = false;
    private volatile int socketPort = -1;
    /** Serializa stop/stats del motor nativo para no usar un handle ya liberado. */
    private final Object nativeLock = new Object();

    // Contadores de diagnóstico para Thread B
    private volatile int diagPtyReads = 0;
    private volatile int diagUsbBytesWritten = 0;
    private volatile int diagUsbWriteErrors = 0;
    private volatile int diagUsbReads = 0;
    private volatile int diagUsbBytesReceived = 0;
    private volatile int diagPtyWrites = 0;
    private volatile int diagPtyWriteErrors = 0;
    private volatile String diagLastError = "none";

    /** Configura el callback para que los logs del bridge aparezcan en la app */
    public void setLogCallback(LogCallback cb) {
        this.logCallback = cb;
    }

    private void bridgeLog(String msg) {
        Log.i(TAG, msg);
        if (logCallback != null) {
            logCallback.onLog("[PtyBridge] " + msg);
        }
    }

    private String getString(int resId, Object... args) {
        if (context != null) {
            return context.getString(resId, args);
        }
        return "ResID:" + resId;
    }

    private void findEndpoints(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            android.hardware.usb.UsbInterface iface = device.getInterface(i);
            for (int j = 0; j < iface.getEndpointCount(); j++) {
                android.hardware.usb.UsbEndpoint ep = iface.getEndpoint(j);
                if (ep.getType() == android.hardware.usb.UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        ep.getDirection() == android.hardware.usb.UsbConstants.USB_DIR_IN) {
                    endpointIn = ep;
                    return;
                }
            }
        }
    }

    /**
     * Abre el puente:
     * 1. Crea el par PTY vía JNI (obtiene master FD y slave path).
     * 2. Abre el UsbSerialPort del dispositivo Arduino.
     * 3. Inicia los dos hilos de forwarding bidireccional.
     *
     * @param ctx        Contexto para recursos
     * @param device     Dispositivo USB detectado
     * @param manager    UsbManager de la app
     * @param connection Conexión ya abierta (openDevice) del dispositivo
     * @param baud       Velocidad serie del firmware serprog (típico: 115200)
     * @return true si todo se abrió correctamente, false en caso de error
     */
    public boolean open(android.content.Context ctx, UsbDevice device, UsbManager manager, UsbDeviceConnection connection, int baud) {
        this.context = ctx;
        this.baudRate = baud;
        this.usbConnection = connection;

        // 1. Crear PTY
        String[] ptyResult = createPty();
        if (ptyResult == null || ptyResult.length < 2) {
            Log.e(TAG, "createPty() falló: posix_openpt no disponible en este kernel.");
            return false;
        }
        try {
            masterFd = Integer.parseInt(ptyResult[0]);
            slavePath = ptyResult[1];
            // FIX: Guardamos el File Descriptor esclavo como "dummy" para evitar
            // que el kernel de Linux cierre la última referencia al PTY y reinicie
            // su configuración de RAW mode (binaria) a Cooked mode (texto),
            // lo cual corrompería los bytes como 0x11 y 0x13.
            if (ptyResult.length >= 3 && ptyResult[2] != null) {
                dummySlaveFd = Integer.parseInt(ptyResult[2]);
            }
        } catch (NumberFormatException e) {
            Log.e(TAG, "FD inválido retornado por createPty(): " + ptyResult[0]);
            return false;
        }
        Log.i(TAG, "PTY creado: masterFd=" + masterFd + " slavePath=" + slavePath + " dummySlaveFd=" + dummySlaveFd);

        // 2. Abrir puerto USB-Serial con usb-serial-for-android
        List<UsbSerialDriver> drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager);
        UsbSerialDriver targetDriver = null;
        for (UsbSerialDriver d : drivers) {
            if (d.getDevice().getDeviceId() == device.getDeviceId()) {
                targetDriver = d;
                break;
            }
        }
        if (targetDriver == null || targetDriver.getPorts().isEmpty()) {
            Log.e(TAG, "No se encontró driver USB-Serial para el dispositivo: " + device.getDeviceName());
            cleanupPty();
            return false;
        }

        usbPort = targetDriver.getPorts().get(0);
        try {
            usbPort.open(connection);
            usbPort.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
            // DTR/RTS en false para NO disparar Auto-Reset del Arduino.
            // El Arduino ya se reinició durante la enumeración USB.
            // Un pulso DTR adicional aquí causaría un SEGUNDO reset,
            // cuya basura del bootloader contaminaría el PTY slave.
            usbPort.setDTR(false);
            usbPort.setRTS(false);
            // Endpoints exactos del puerto abierto (necesarios para el motor nativo).
            endpointIn = usbPort.getReadEndpoint();
            endpointOut = usbPort.getWriteEndpoint();
            if (endpointIn == null) {
                findEndpoints(device);
            }
            isFtdi = targetDriver instanceof FtdiSerialDriver;
        } catch (IOException e) {
            Log.e(TAG, "Error abriendo UsbSerialPort: " + e.getMessage());
            cleanupPty();
            return false;
        }

        // 3. Crear ParcelFileDescriptor ADOPTANDO el master FD.
        // adoptFd() transfiere la propiedad del FD al PFD: el PFD lo cerrará
        // en cleanupPfd(). Usamos adoptFd (no fromFd) para evitar que un
        // dup() temporal sea GC'd y cierre el FD original.
        masterPfd = ParcelFileDescriptor.adoptFd(masterFd);

        // 4. NO iniciar hilos de forwarding aquí.
        // Se inician DESPUÉS del purge+handshake con startForwarding().
        // Esto evita que los hilos reenvíen basura del bootloader al PTY slave.
        Log.i(TAG, "PtyBridge preparado: flashrom usará " + slavePath + " a " + baudRate + " bps");
        return true;
    }

    /**
     * Inicia los hilos de forwarding bidireccional PTY↔USB.
     * DEBE llamarse DESPUÉS de purge() y testHandshake(), justo antes de flashrom.
     * Si se llama antes, los hilos reenviarán basura del bootloader al PTY slave
     * y flashrom leerá esa basura como respuesta corrupta.
     *
     * Equivale a {@code startForwarding(false)} (PTY).
     */
    public boolean startForwarding() {
        return startForwarding(false);
    }

    /**
     * Inicia el forwarding eligiendo transporte:
     * 1) Socket TCP local con motor nativo (si preferSocket),
     * 2) PTY con motor nativo,
     * 3) PTY con hilos Java (compatibilidad, si el motor nativo no arranca).
     *
     * El forwarding es transparente: no interpreta ni inyecta bytes de control.
     * El handshake serprog se hace antes, en {@link #prepareForFlashromSession(long)}.
     *
     * @param preferSocket true para exponer serprog por 127.0.0.1 (sólo válido para serprog)
     * @return true si el forwarding quedó activo por alguna de las vías
     */
    public boolean startForwarding(boolean preferSocket) {
        if (running) {
            Log.w(TAG, "startForwarding() llamado pero ya está running — ignorando");
            return true;
        }

        // 1) Socket TCP loopback + motor nativo
        if (preferSocket) {
            if (startNativeEngine(true)) {
                running = true;
                bridgeLog("Motor nativo C++ activo — transporte Socket TCP 127.0.0.1:" + socketPort);
                return true;
            }
            bridgeLog("[WARN] No se pudo iniciar el Socket TCP local; se usará PTY");
        }

        // 2) PTY + motor nativo
        if (startNativeEngine(false)) {
            running = true;
            bridgeLog("Motor nativo C++ activo — transporte PTY " + slavePath);
            return true;
        }

        // 3) Compatibilidad: hilos Java originales sobre el PTY
        if (masterFd < 0) {
            bridgeLog("[ERROR] Sin PTY disponible: no se puede iniciar el forwarding");
            return false;
        }
        bridgeLog("[WARN] Motor nativo no disponible — usando hilos Java (modo compatibilidad)");
        running = true;
        masterToUsbReady = false;
        usbToMasterReady = false;
        startForwardingThreads();
        waitForwardingReady();
        bridgeLog("Forwarding activo — puente PTY↔USB listo");
        return true;
    }

    /** Arranca usb_bridge.cpp sobre el socket loopback (useSocket) o sobre el master PTY. */
    private boolean startNativeEngine(boolean useSocket) {
        final UsbDeviceConnection conn = this.usbConnection;
        if (conn == null || endpointIn == null || endpointOut == null) {
            bridgeLog("Motor nativo: endpoints/conexión USB no disponibles");
            return false;
        }
        int usbFd = conn.getFileDescriptor();
        if (usbFd < 0) return false;

        int listenFd = -1;
        int port = -1;
        if (useSocket) {
            int[] server;
            try {
                server = createLoopbackServer();
            } catch (Throwable t) {
                bridgeLog("createLoopbackServer falló: " + t.getMessage());
                return false;
            }
            if (server == null || server.length < 2) return false;
            listenFd = server[0];
            port = server[1];
        } else if (masterFd < 0) {
            return false;
        }

        long handle;
        try {
            handle = nativeBridgeStart(usbFd,
                    endpointIn.getAddress(), endpointOut.getAddress(), endpointIn.getMaxPacketSize(),
                    useSocket ? -1 : masterFd, listenFd, isFtdi);
        } catch (Throwable t) {
            bridgeLog("nativeBridgeStart falló: " + t.getMessage());
            handle = 0;
        }
        if (handle == 0) {
            if (listenFd >= 0) closeFd(listenFd);
            return false;
        }
        nativeHandle = handle;
        socketMode = useSocket;
        socketPort = port;
        return true;
    }

    private void stopNativeEngine() {
        synchronized (nativeLock) {
            long h = nativeHandle;
            nativeHandle = 0;
            if (h != 0) {
                try {
                    nativeBridgeStop(h);
                } catch (Throwable t) {
                    Log.w(TAG, "nativeBridgeStop: " + t.getMessage());
                }
            }
            socketMode = false;
            socketPort = -1;
        }
    }

    /**
     * Prepara la sesión serprog antes de lanzar flashrom:
     * 1) activa DTR/RTS y drena el arranque,
     * 2) handshake HELLO (firmware nuevo, versionado),
     * 3) fallback NOP/ACK (firmware estándar o legacy),
     * 4) purga buffers.
     *
     * El control es siempre solicitado: no se escanea el flujo de datos SPI,
     * así que un dato que contenga 0xAA 0x55 no puede confundirse con un beacon.
     *
     * @return true si el programador respondió, false por timeout o error.
     */
    public boolean prepareForFlashromSession(long timeoutMs) {
        // Copia local: close() puede poner usbPort a null desde otro hilo
        // (onDestroy, desconexión USB o reconexión) mientras se ejecuta este
        // método. Usar el campo directamente entre la comprobación y setRTS()
        // provocaba el NPE de Crashlytics 151f4af3f7a67cdbf6197cbec9d3db55.
        final UsbSerialPort port = this.usbPort;
        if (port == null) {
            bridgeLog("prepareForFlashromSession: puerto USB no disponible");
            return false;
        }
        if (running) {
            bridgeLog("prepareForFlashromSession: forwarding ya activo");
            return true;
        }

        try {
            port.setDTR(true);
            port.setRTS(true);
            bridgeLog("DTR/RTS activados — detectando firmware serprog");
        } catch (Exception e) {
            // IOException si el puerto se cerró, o RuntimeException del driver
            // si close() lo dejó en un estado inconsistente.
            bridgeLog("Error activando DTR/RTS: " + e.getMessage());
            return false;
        }

        final long now = System.currentTimeMillis();
        final long budget = Math.max(2000L, timeoutMs);
        final long deadline = now + budget;
        final long helloDeadline = now + Math.min(HELLO_PHASE_MS, budget * 3 / 5);

        // 1) HELLO: firmware nuevo (v1.9.10+) con versión y capacidades.
        SerprogHandshake.HelloInfo hello = handshakeHello(port, helloDeadline);
        if (hello != null) {
            bridgeLog("Firmware serprog detectado: v" + hello.version
                    + " caps=0x" + Integer.toHexString(hello.capabilities));
            purge();
            return true;
        }

        // 2) NOP/ACK: firmware estándar (frser-arduino, RP2040, STM32...) o
        //    firmware custom antiguo que no conoce HELLO.
        if (handshakeNop(port, deadline)) {
            bridgeLog("Firmware serprog estándar detectado (NOP/ACK)");
            purge();
            return true;
        }

        bridgeLog("Handshake serprog fallido: el programador no responde");
        return false;
    }

    /**
     * Prepara la sesión serial para programadores que NO envían beacon
     * (buspirate_spi, spidriver, etc.):
     * 1) activa DTR/RTS para habilitar flujo de datos CH340/FTDI/CP2102,
     * 2) espera breve estabilización,
     * 3) purga buffers residuales.
     *
     * @return true si todo fue bien, false si hay error.
     */
    public boolean prepareForSerialSession() {
        final UsbSerialPort port = this.usbPort;
        if (port == null) {
            bridgeLog("prepareForSerialSession: puerto USB no disponible");
            return false;
        }
        if (running) {
            bridgeLog("prepareForSerialSession: forwarding ya activo");
            return true;
        }

        try {
            port.setDTR(true);
            port.setRTS(true);
            bridgeLog("DTR/RTS activados — programador serial listo");
            // Breve espera de estabilización sin beacon
            Thread.sleep(500);
            purge();
        } catch (Exception e) {
            bridgeLog("Error preparando sesión serial: " + e.getMessage());
            return false;
        }
        return true;
    }

    /**
     * Fase HELLO: envía el comando y busca una trama válida de 8 bytes.
     * Reintenta mientras el firmware esté arrancando o se haya reseteado por DTR.
     */
    private SerprogHandshake.HelloInfo handshakeHello(UsbSerialPort port, long deadlineMs) {
        byte[] readBuf = new byte[64];
        byte[] frameBuf = new byte[128];
        int frameLen = 0;
        long nextSend = 0;

        while (System.currentTimeMillis() < deadlineMs) {
            if (!port.isOpen()) return null;
            final long now = System.currentTimeMillis();
            if (now >= nextSend) {
                try {
                    port.write(SerprogHandshake.helloRequest(), 1, USB_TIMEOUT_MS);
                } catch (Exception e) {
                    diagLastError = "hello-write: " + e.getMessage();
                    return null;
                }
                nextSend = now + HANDSHAKE_RETRY_MS;
            }

            int n;
            try {
                n = port.read(readBuf, HANDSHAKE_READ_TIMEOUT_MS);
            } catch (Exception e) {
                diagLastError = "hello-read: " + e.getMessage();
                return null;
            }
            if (n <= 0) continue;

            // Conservar solo los últimos bytes necesarios si el buffer se llena.
            if (frameLen + n > frameBuf.length) {
                int keep = Math.min(frameLen, SerprogHandshake.HELLO_FRAME_LEN - 1);
                System.arraycopy(frameBuf, frameLen - keep, frameBuf, 0, keep);
                frameLen = keep;
            }
            System.arraycopy(readBuf, 0, frameBuf, frameLen, n);
            frameLen += n;

            SerprogHandshake.HelloInfo[] out = new SerprogHandshake.HelloInfo[1];
            if (SerprogHandshake.findHelloFrame(frameBuf, frameLen, out) >= 0) {
                return out[0];
            }

            // Si el firmware responde NAK a HELLO, no insistir: es un firmware
            // estándar o legacy. Se pasa directamente al fallback NOP/ACK.
            if (SerprogHandshake.containsNak(frameBuf, frameLen)) {
                return null;
            }
        }
        return null;
    }

    /**
     * Fase NOP/ACK: confirma que el firmware está vivo y en el bucle de comandos.
     * Sirve para frser-arduino, RP2040/STM32 y el firmware custom antiguo.
     */
    private boolean handshakeNop(UsbSerialPort port, long deadlineMs) {
        byte[] buf = new byte[64];
        long nextSend = 0;

        while (System.currentTimeMillis() < deadlineMs) {
            if (!port.isOpen()) return false;
            final long now = System.currentTimeMillis();
            if (now >= nextSend) {
                try {
                    port.write(SerprogHandshake.nopRequest(), 1, USB_TIMEOUT_MS);
                } catch (Exception e) {
                    diagLastError = "nop-write: " + e.getMessage();
                    return false;
                }
                nextSend = now + HANDSHAKE_RETRY_MS;
            }

            int n;
            try {
                n = port.read(buf, HANDSHAKE_READ_TIMEOUT_MS);
            } catch (Exception e) {
                diagLastError = "nop-read: " + e.getMessage();
                return false;
            }
            for (int i = 0; i < n; i++) {
                if ((buf[i] & 0xFF) == SerprogHandshake.S_ACK) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Devuelve el path del slave PTY para pasárselo a flashrom:
     * "-p serprog:dev=" + getSlavePath() + ":" + getBaudRate()
     */
    public String getSlavePath() {
        return slavePath;
    }

    public int getBaudRate() {
        return baudRate;
    }

    /** True si flashrom debe conectarse por serprog:ip=127.0.0.1:{@link #getSocketPort()}. */
    public boolean isSocketMode() {
        return socketMode && socketPort > 0;
    }

    /** Transporte realmente iniciado, incluidos los modos de compatibilidad. */
    public String getTransportLabel() {
        if (isSocketMode()) return "TCP ↔ USB (C++)";
        return nativeHandle != 0 ? "PTY ↔ USB (C++)" : "PTY ↔ USB (Java)";
    }

    public int getSocketPort() {
        return socketPort;
    }

    /** True si el forwarding lo realiza el motor C++ (no los hilos Java de compatibilidad). */
    public boolean isNativeEngineActive() {
        return nativeHandle != 0;
    }

    /**
     * Detiene los hilos y libera todos los recursos (PTY + puerto USB-serial).
     * Seguro llamarlo desde onDestroy() o cuando flashrom termina.
     */
    public void close() {
        running = false;

        // El motor nativo usa el FD USB y el master PTY: detenerlo ANTES de cerrarlos.
        stopNativeEngine();

        // Interrumpir hilos
        if (threadMasterToUsb != null) {
            threadMasterToUsb.interrupt();
            threadMasterToUsb = null;
        }
        if (threadUsbToMaster != null) {
            threadUsbToMaster.interrupt();
            threadUsbToMaster = null;
        }

        cleanupPort();
        cleanupPfd();
        cleanupPty();
        Log.i(TAG, "PtyBridge cerrado.");
    }

    /** Reporte de diagnóstico de Thread A/B para depuración visible en la app */
    public String getDiagnosticReport() {
        synchronized (nativeLock) {
            final long h = nativeHandle;
            if (h != 0) {
                try {
                    long[] s = nativeBridgeStats(h);
                    if (s != null && s.length >= 9) {
                        return "engine=native-cpp transport=" + (socketMode ? "socket:127.0.0.1:" + socketPort : "pty:" + slavePath)
                                + " usbRx=" + s[0] + "B usbTx=" + s[1] + "B"
                                + " rxXfers=" + s[2] + " txXfers=" + s[3]
                                + " usbErrors=" + s[4] + " commErrors=" + s[5]
                                + " clients=" + s[6]
                                + " dropped=" + s[7] + "B deviceGone=" + (s[8] != 0)
                                + " alive=" + nativeBridgeIsRunning(h)
                                + " lastError=" + nativeBridgeLastError(h);
                    }
                } catch (Throwable t) {
                    return "engine=native-cpp (stats no disponibles: " + t.getMessage() + ")";
                }
            }
        }
        return "engine=java ptyReads=" + diagPtyReads + " usbBytesWritten=" + diagUsbBytesWritten
                + " usbWriteErrors=" + diagUsbWriteErrors
                + " usbReads=" + diagUsbReads + " usbBytesRecv=" + diagUsbBytesReceived
                + " ptyWrites=" + diagPtyWrites + " ptyErrors=" + diagPtyWriteErrors
                + " lastError=" + diagLastError;
    }

    /** True si el puente está preparado (PTY creado + USB abierto). */
    public boolean isOpen() {
        return slavePath != null && usbPort != null;
    }

    /** True si los hilos de forwarding PTY↔USB están activos. */
    public boolean isForwardingActive() {
        return running;
    }

    /**
     * Ajusta las líneas DTR/RTS sobre el puerto serie abierto (solo cuando el
     * usuario ya eligió el modo de trabajo y sin dispararlo automáticamente
     * al conectar un puente serie genérico).
     */
    public boolean setControlLines(boolean dtr, boolean rts) {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen()) {
            return false;
        }
        try {
            port.setDTR(dtr);
            port.setRTS(rts);
            return true;
        } catch (Exception e) {
            bridgeLog("Error ajustando DTR/RTS: " + e.getMessage());
            return false;
        }
    }

    /**
     * Secuencia clásica de entrada en bootloader ROM para placas Espressif
     * (GPIO0/EN mediante DTR/RTS), invocada únicamente bajo petición explícita
     * del flujo ESP Serial Flasher.
     */
    public boolean pulseEspBootloaderReset() {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen()) {
            return false;
        }
        try {
            port.setDTR(false);
            port.setRTS(true);
            Thread.sleep(100);
            port.setDTR(true);
            port.setRTS(false);
            Thread.sleep(50);
            port.setDTR(false);
            purge();
            return true;
        } catch (Exception e) {
            bridgeLog("Error en pulso bootloader ESP: " + e.getMessage());
            return false;
        }
    }

    /**
     * Devuelve un {@link java.io.InputStream} directo sobre el {@link UsbSerialPort}
     * abierto (para protocolos en espacio de usuario como Arduino I2C EEPROM o
     * Bus Pirate binario I2C) cuando el forwarding PTY↔USB no está activo.
     */
    public java.io.InputStream createDirectSerialInputStream() {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen() || running) {
            return null;
        }
        return new java.io.InputStream() {
            private final byte[] single = new byte[1];
            @Override
            public int read() throws IOException {
                int n = read(single, 0, 1);
                return n <= 0 ? -1 : (single[0] & 0xFF);
            }
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (len <= 0) return 0;
                byte[] tmp = new byte[Math.min(len, BUFFER_SIZE)];
                for (int attempt = 0; attempt < 20; attempt++) {
                    if (!port.isOpen()) return -1;
                    int n = port.read(tmp, 100);
                    if (n > 0) {
                        System.arraycopy(tmp, 0, b, off, n);
                        return n;
                    }
                }
                return -1;
            }
        };
    }

    /** Devuelve un {@link java.io.OutputStream} directo sobre el {@link UsbSerialPort} abierto. */
    public java.io.OutputStream createDirectSerialOutputStream() {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen() || running) {
            return null;
        }
        return new java.io.OutputStream() {
            @Override
            public void write(int b) throws IOException {
                port.write(new byte[] { (byte) (b & 0xFF) }, 1, USB_TIMEOUT_MS * 4);
            }
            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                if (len <= 0) return;
                byte[] chunk = (off == 0 && len == b.length)
                        ? b : java.util.Arrays.copyOfRange(b, off, off + len);
                port.write(chunk, chunk.length, USB_TIMEOUT_MS * 4);
            }
        };
    }

    /**
     * Descarta toda la basura acumulada en el buffer USB y el PTY master.
     * Llamar ANTES de iniciar flashrom para que lo primero que lea sea
     * el ACK real del Arduino y no restos del bootloader o ruido del CH340.
     */
    public void purge() {
        // Evitar carreras con los hilos de forwarding: drenar aquí mientras Thread A/B
        // están activos puede duplicar/perder bytes y romper SYNC de serprog.
        if (running) {
            bridgeLog(getString(R.string.str_log_bridge_purge_skipped));
            return;
        }
        // Drenar buffer USB con reintentos (el bootloader puede seguir enviando)
        final UsbSerialPort port = this.usbPort;
        if (port != null) {
            byte[] drain = new byte[BUFFER_SIZE];
            int totalDrained = 0;
            for (int attempt = 0; attempt < 3; attempt++) {
                if (this.usbPort == null || !port.isOpen()) {
                    break;
                }
                try {
                    int n;
                    while (this.usbPort != null && (n = port.read(drain, 20)) > 0) {
                        totalDrained += n;
                    }
                    Thread.sleep(50); // Esperar por datos rezagados
                } catch (Exception ignored) {
                    break;
                }
            }
            if (totalDrained > 0) {
                Log.i(TAG, "Purge USB: descartados " + totalDrained + " bytes de basura");
            }
        }
        // Drenar buffer PTY master (bytes que ya pasaron del USB al PTY)
        if (masterPfd != null) {
            try {
                FileInputStream masterIn = new FileInputStream(masterPfd.getFileDescriptor());
                int avail = masterIn.available();
                if (avail > 0) {
                    byte[] skip = new byte[avail];
                    masterIn.read(skip);
                    Log.i(TAG, "Purge PTY: descartados " + avail + " bytes del master");
                }
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Test de handshake completo: envía SYNCNOP (0x10) + NOP (0x00) y verifica
     * que el Arduino responde la secuencia correcta: 0x15 0x06 0x06.
     *
     * Esto prueba 3 cosas a la vez:
     * - Que el comando 0x10 llega íntegro al Arduino
     * - Que el firmware responde NAK+ACK (protocolo serprog correcto)
     * - Que los bytes de vuelta viajan íntegros por USB y por el PTY
     *
     * @return String con el diagnóstico legible (para mostrar en el log de la app)
     */
    public String testHandshake() {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen())
            return "[ERROR] Puerto USB no disponible";
        try {
            // 1) SYNCNOP (0x10) -> esperado: 15 06
            port.write(new byte[] { 0x10 }, 1, USB_TIMEOUT_MS);
            byte[] syncResp = readUsbResponse(2, 5);
            Log.i(TAG, "Handshake test SYNCNOP: [" + bytesToHex(syncResp, syncResp.length) + "]");

            // 2) NOP (0x00) -> esperado: 06
            port.write(new byte[] { 0x00 }, 1, USB_TIMEOUT_MS);
            byte[] nopResp = readUsbResponse(1, 3);
            Log.i(TAG, "Handshake test NOP: [" + bytesToHex(nopResp, nopResp.length) + "]");

            // 3) Query Programmer Name (0x03) -> esperado: 06 + 16 bytes
            port.write(new byte[] { 0x03 }, 1, USB_TIMEOUT_MS);
            byte[] nameResp = readUsbResponse(17, 6);
            Log.i(TAG, "Handshake test NAME: [" + bytesToHex(nameResp, nameResp.length) + "]");

            boolean syncOk = syncResp.length >= 2
                    && (syncResp[0] & 0xFF) == 0x15
                    && (syncResp[1] & 0xFF) == 0x06;
            boolean nopOk = nopResp.length >= 1
                    && (nopResp[0] & 0xFF) == 0x06;
            boolean nameOk = nameResp.length >= 17
                    && (nameResp[0] & 0xFF) == 0x06;

            if (!syncOk || !nopOk || !nameOk) {
                return "[FALLO] Handshake incompleto: SYNC=" + bytesToHex(syncResp, syncResp.length)
                        + " NOP=" + bytesToHex(nopResp, nopResp.length)
                        + " NAME=" + bytesToHex(nameResp, nameResp.length);
            }

            byte[] nameBytes = new byte[16];
            System.arraycopy(nameResp, 1, nameBytes, 0, 16);
            String progName = new String(nameBytes).trim();
            return "[OK] Handshake completo: SYNC=" + bytesToHex(syncResp, syncResp.length)
                    + " NOP=" + bytesToHex(nopResp, nopResp.length)
                    + " NAME='" + progName + "'";

        } catch (Exception e) {
            Log.w(TAG, "Handshake test fallo: " + e.getMessage());
            return "[ERROR] Excepción en test: " + e.getMessage();
        }
    }

    private byte[] readUsbResponse(int minBytes, int maxAttempts) throws IOException, InterruptedException {
        final UsbSerialPort port = this.usbPort;
        if (port == null || !port.isOpen()) return new byte[0];
        byte[] readBuf = new byte[64];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();

        for (int attempt = 0; attempt < maxAttempts && out.size() < minBytes; attempt++) {
            if (this.usbPort == null) break;
            int n = port.read(readBuf, USB_TIMEOUT_MS);
            if (n > 0) {
                out.write(readBuf, 0, n);
            }
            if (out.size() < minBytes) {
                Thread.sleep(40);
            }
        }
        return out.toByteArray();
    }

    /**
     * Test end-to-end: envía SYNCNOP a través del PTY slave (como flashrom)
     * y verifica que la respuesta del Arduino llega de vuelta por toda la cadena.
     * REQUIERE que startForwarding() ya se haya llamado.
     */
    public String testPtyRoundTrip() {
        if (!running)
            return "[ERROR] Forwarding no iniciado — llama startForwarding() primero";
        if (slavePath == null)
            return "[ERROR] Slave PTY no disponible";
        return nativeTestRoundTrip(slavePath);
    }

    // -------- Privados --------

    private void startForwardingThreads() {
        // Hilo A: PTY master → USB (lo que flashrom escribe al puerto serie virtual)
        threadMasterToUsb = new Thread(() -> {
            int totalSent = 0;
            diagPtyReads = 0;
            diagUsbBytesWritten = 0;
            diagUsbWriteErrors = 0;
            masterToUsbReady = true;
            boolean firstWriteLogged = false;
            bridgeLog(getString(R.string.str_log_pty_bridge_ready, getTransportLabel()) + " (JNI Native Read) — masterFd=" + masterFd);
            
            byte[] buf = new byte[BUFFER_SIZE];
            while (running && !Thread.currentThread().isInterrupted()) {
                // Leer del PTY usando JNI no-bloqueante (timeout 10ms para no saturar CPU)
                int n = readFd(masterFd, buf, 10);
                
                if (n < 0) {
                    if (running) {
                        diagLastError = "pty-jni-read: error";
                        bridgeLog(getString(R.string.str_log_pty_jni_read_error));
                    }
                    break;
                }
                
                final UsbSerialPort port = this.usbPort;
                if (n > 0 && port != null) {
                    diagPtyReads++;
                    if (!firstWriteLogged) {
                        Log.d(TAG, "PTY→USB write " + n + " bytes");
                        firstWriteLogged = true;
                    }
                    // Debug: loggear los primeros bytes enviados por flashrom
                    if (totalSent < DEBUG_HEX_LIMIT) {
                        int logLen = Math.min(n, DEBUG_HEX_LIMIT - totalSent);
                        String debugMsg = "[PTY→USB] " + n + " B: " + bytesToHex(buf, logLen);
                        Log.d(TAG, debugMsg);
                        bridgeLog(debugMsg);
                    }
                    totalSent += n;
                    try {
                        // El UART se maneja como un flujo binario. Mantener cada
                        // lectura del PTY intacta evita separar cabeceras/payloads
                        // de O_SPIOP y evita depender de temporizaciones del CH340.
                        port.write(buf, n, USB_TIMEOUT_MS);
                        diagUsbBytesWritten += n;
                    } catch (Exception e) {
                        diagUsbWriteErrors++;
                        if (running) {
                            diagLastError = "usb-write: " + e.getMessage();
                            Log.w(TAG, "Error escribiendo a USB: " + e.getMessage());
                            bridgeLog(getString(R.string.str_log_usb_write_error, e.getMessage()));
                        }
                    }
                }
            }
            bridgeLog(getString(R.string.str_log_thread_a_finish, diagPtyReads, diagUsbBytesWritten));
        }, "PtyBridge-master-to-usb");
        threadMasterToUsb.setDaemon(true);
        threadMasterToUsb.start();

        // Hilo B: USB → PTY master (respuestas del Arduino que flashrom lee)
        // Usa UsbRequest asíncrono y JNI writeFd no-bloqueante para máximo rendimiento.
        threadUsbToMaster = new Thread(() -> {
            int totalReceived = 0;
            int zeroReads = 0;
            diagUsbReads = 0;
            diagUsbBytesReceived = 0;
            diagPtyWrites = 0;
            diagPtyWriteErrors = 0;
            diagLastError = "none";
            usbToMasterReady = true;
            bridgeLog(getString(R.string.str_log_thread_b_start, masterFd, (endpointIn != null ? getString(R.string.str_log_usb_async_jni_pty) : getString(R.string.str_log_usb_sync_jni_pty))));

            UsbRequest request = null;
            ByteBuffer buffer = null;
            boolean isQueued = false;
            if (endpointIn != null && usbConnection != null) {
                try {
                    request = new UsbRequest();
                    request.initialize(usbConnection, endpointIn);
                    // Usamos allocateDirect para mejor rendimiento con JNI/USB
                    buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
                } catch (Exception e) {
                    bridgeLog("Error inicializando UsbRequest: " + e.getMessage());
                    request = null;
                    buffer = null;
                }
            }

            byte[] buf = new byte[BUFFER_SIZE];
            try {
                while (running && !Thread.currentThread().isInterrupted()) {
                    try {
                        final UsbSerialPort port = this.usbPort;
                        if (port != null) {
                            int n = 0;
                            if (request != null && buffer != null) {
                                // MODO ASÍNCRONO: UsbRequest.queue() + requestWait()
                                if (!isQueued) {
                                    buffer.clear();
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        isQueued = request.queue(buffer);
                                    } else {
                                        isQueued = request.queue(buffer, BUFFER_SIZE);
                                    }
                                    if (!isQueued) {
                                        bridgeLog(getString(R.string.str_log_usb_request_failed));
                                        sleepQuietly(100);
                                        continue;
                                    }
                                }

                                UsbRequest response = null;
                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        response = usbConnection != null ? usbConnection.requestWait(200) : null;
                                    } else {
                                        response = usbConnection != null ? usbConnection.requestWait() : null;
                                    }
                                } catch (Exception e) {
                                    // Timeout o error
                                }

                                if (response == request) {
                                    isQueued = false;
                                    n = buffer.position();
                                    buffer.flip();
                                    buffer.get(buf, 0, n);
                                } else if (response == null) {
                                    // Timeout: la petición sigue en cola esperando datos.
                                    // En la siguiente iteración continuamos esperando sin reencolar.
                                    continue;
                                }
                            } else {
                                // FALLBACK: Lectura bloqueante estándar si no hay endpointIn
                                n = port.read(buf, 200);
                            }

                            diagUsbReads++;
                            if (n > 0) {
                                zeroReads = 0;
                                diagUsbBytesReceived += n;

                                // Forwarding transparente: no se interpretan los
                                // datos SPI. Cualquier 0xAA 0x55 es dato legítimo.

                                // Loggear primeros bytes recibidos del Arduino
                                if (totalReceived < DEBUG_HEX_LIMIT) {
                                    int logLen = Math.min(n, DEBUG_HEX_LIMIT - totalReceived);
                                    bridgeLog("USB→PTY RECV [" + n + "B]: " + bytesToHex(buf, logLen));
                                }
                                totalReceived += n;

                                // Escribir al master PTY usando JNI no-bloqueante
                                int written = writeFd(masterFd, buf, n);
                                if (written >= 0) {
                                    diagPtyWrites++;
                                } else {
                                    diagPtyWriteErrors++;
                                    diagLastError = "jni-write-error";
                                    bridgeLog(getString(R.string.str_log_pty_jni_write_error));
                                }
                            } else {
                                zeroReads++;
                                if (zeroReads == 50) {
                                    bridgeLog(getString(R.string.str_log_usb_timeout_50));
                                }
                            }
                        }
                    } catch (Exception e) {
                        if (isQueued && request != null) {
                            try {
                                request.cancel();
                            } catch (Exception ignored) {}
                            isQueued = false;
                        }
                        if (running) {
                            diagLastError = "read: " + e.getMessage();
                            bridgeLog(getString(R.string.str_log_usb_read_error, e.getMessage()));
                        }
                    }
                }
            } finally {
                if (request != null) {
                    try {
                        if (isQueued) {
                            request.cancel();
                            isQueued = false;
                        }
                        request.close();
                    } catch (Exception ignored) {}
                }
            }
            bridgeLog(getString(R.string.str_log_thread_b_finish, totalReceived, diagPtyWrites));
        }, "PtyBridge-usb-to-master");
        threadUsbToMaster.setDaemon(true);
        threadUsbToMaster.start();
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void waitForwardingReady() {
        for (int i = 0; i < 20 && running; i++) {
            if (masterToUsbReady && usbToMasterReady) {
                return;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (!(masterToUsbReady && usbToMasterReady)) {
            Log.w(TAG, "Forwarding arrancó sin confirmación completa de ambos hilos");
        }
    }

    /**
     * Convierte los primeros 'len' bytes del buffer a string hexadecimal legible.
     */
    private static String bytesToHex(byte[] buf, int len) {
        StringBuilder sb = new StringBuilder(len * 3);
        for (int i = 0; i < len; i++) {
            if (i > 0)
                sb.append(' ');
            sb.append(String.format("%02X", buf[i] & 0xFF));
        }
        return sb.toString();
    }

    private void cleanupPort() {
        if (usbPort != null) {
            try {
                usbPort.close();
            } catch (IOException ignored) {
            }
            usbPort = null;
        }
        if (usbConnection != null) {
            usbConnection.close();
            usbConnection = null;
        }
    }

    private void cleanupPfd() {
        if (masterPfd != null) {
            try {
                masterPfd.close();
            } catch (IOException ignored) {
            }
            masterPfd = null;
        }
    }

    private void cleanupPty() {
        // El FD real es cerrado por masterPfd.close() en cleanupPfd()
        // (adoptFd transfirió la propiedad al PFD).
        // Aquí solo limpiamos el estado Java y el dummySlaveFd.
        masterFd = -1;
        slavePath = null;
        if (dummySlaveFd >= 0) {
            closeFd(dummySlaveFd);
            dummySlaveFd = -1;
        }
    }
}
