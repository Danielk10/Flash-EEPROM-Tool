package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.DeviceProfile;
import com.diamon.curso.core.OperationCoordinator;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.PtyBridge;
import com.diamon.curso.core.UsbController;

import android.content.Context;

import com.diamon.curso.R;

import java.io.File;
import java.io.IOException;

/** Prepara el proceso una vez reservada la sesión y conserva la propiedad del puerto hasta terminar. */
public final class BackendLauncher {
    private final Context app;
    private final UsbController usb;
    private final OperationCoordinator operations = OperationCoordinator.getInstance();

    public BackendLauncher(Context context, UsbController usb) {
        this.app = context.getApplicationContext();
        this.usb = usb;
    }

    public void checkSession(OperationCoordinator.ActiveSession session) throws IOException {
        if (operations.getActiveSession() != session || session.cancelRequested ||
                session.disconnectedDuringOp || !operations.isUsbSessionStillValid(session.request)) {
            throw new IOException(app.getString(R.string.str_err_logical_usb_lost));
        }
    }

    public ProgrammerBackend.PreparedInvocation prepare(ProgrammerBackend backend, OperationRequest request,
                                                        OperationCoordinator.ActiveSession session) throws IOException {
        checkSession(session);
        if (SerialOptions.offline(request)) return backend.prepare(app, request, null);
        DeviceProfile device = usb.getCurrentDeviceProfile();
        if (!usb.isConnected() || !ProgrammerRouter.matchesEngine(device, request.engineId)
                || !device.isChannelValid(request.channel)) {
            throw new IOException(app.getString(R.string.v2_incompatible_operation));
        }
        if (CapabilityRegistry.ENGINE_MINIPRO.equals(request.engineId)
                && request.operationType != OperationType.IDENTIFY_PROGRAMMER
                && !MiniproBackend.isPresenceCheck(request.customArgs) && request.programmerSpec.isEmpty()) {
            throw new IOException(app.getString(R.string.v2_probe_required));
        }
        int baud = SerialOptions.baud(request);
        if (CapabilityRegistry.ENGINE_AVRDUDE.equals(request.engineId)
                && (device.transport == DeviceProfile.Transport.SERIAL_BRIDGE) != (baud > 0)) {
            throw new IOException(app.getString(R.string.v2_incompatible_operation));
        }
        if (baud == 0) {
            usb.closePtyBridge();
            return backend.prepare(app, request, null);
        }
        if (!usb.openSerialPort(baud, true)) throw new IOException(app.getString(R.string.v2_serial_failed));
        PtyBridge bridge = usb.getPtyBridge();
        if (bridge == null || !bridge.isOpen()) throw new IOException(app.getString(R.string.v2_serial_failed));
        ProgrammerBackend.PreparedInvocation invocation = backend.prepare(app, request, bridge.getSlavePath());
        checkSession(session);
        bridge.purge();
        if (CapabilityRegistry.ENGINE_ESPFLASHER.equals(request.engineId) && !request.customArgs.contains("--no-reset")) {
            bridge.pulseEspBootloaderReset();
        } else if (CapabilityRegistry.ENGINE_AVRDUDE.equals(request.engineId)
                && "arduino".equalsIgnoreCase(AvrdudeBackend.resolveProgrammerId(request))) {
            bridge.setControlLines(true, false);
        }
        if (!bridge.startForwarding(false)) throw new IOException(app.getString(R.string.v2_serial_failed));
        return invocation;
    }

    public static void releaseStaging(OperationRequest request) {
        File frozen = request.frozenInputFile;
        if (frozen != null && !frozen.equals(request.targetFile)) frozen.delete();
    }
}
