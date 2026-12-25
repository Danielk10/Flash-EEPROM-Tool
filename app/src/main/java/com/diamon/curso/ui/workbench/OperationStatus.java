package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.diamon.curso.R;
import com.diamon.curso.core.OperationCoordinator;
import com.diamon.curso.core.OperationResult;

import java.util.Locale;

/** Presenta la sesión activa, incluso al volver a crear la pantalla durante una lectura. */
public final class OperationStatus implements OperationCoordinator.SessionObserver {
    private final Activity activity;
    private final Runnable refresh;
    private final View layoutOpStatus;
    private final TextView tvOpPhase;
    private final ProgressBar pbOpProgress;
    private final OperationCoordinator coordinator = OperationCoordinator.getInstance();
    private boolean attached;

    public OperationStatus(Activity activity, Runnable refresh, Runnable abort) {
        this.activity = activity;
        this.refresh = refresh;
        layoutOpStatus = activity.findViewById(R.id.layoutOpStatus);
        tvOpPhase = activity.findViewById(R.id.tvOpPhase);
        pbOpProgress = activity.findViewById(R.id.pbOpProgress);
        View stop = activity.findViewById(R.id.btnOpStop);
        if (stop != null) stop.setOnClickListener(v -> abort.run());
        attached = true;
        coordinator.addObserver(this);
        OperationCoordinator.ActiveSession active = coordinator.getActiveSession();
        if (active != null) showOperationStatusBar(active);
    }

    public void detach() {
        attached = false;
        coordinator.removeObserver(this);
    }

    public void showProcess(String label) {
        if (layoutOpStatus == null || layoutOpStatus.getVisibility() == View.VISIBLE) return;
        layoutOpStatus.setVisibility(View.VISIBLE);
        if (tvOpPhase != null) tvOpPhase.setText(label == null
                ? activity.getString(R.string.v2_op_phase_running) : label);
        if (pbOpProgress != null) pbOpProgress.setIndeterminate(true);
    }

    public void hideProcess() {
        if (!coordinator.isBusy()) hideOperationStatusBar(null);
    }

    @Override public void onSessionStarted(OperationCoordinator.ActiveSession session) {
        activity.runOnUiThread(() -> {
            if (!attached || coordinator.getActiveSession() != session) return;
            showOperationStatusBar(session);
            refresh.run();
        });
    }

    @Override public void onSessionProgress(OperationCoordinator.ActiveSession session,
                                            OperationCoordinator.ProgressEvent event) {
        activity.runOnUiThread(() -> {
            if (attached && coordinator.getActiveSession() == session) updateOperationProgressBar(event);
        });
    }

    @Override public void onSessionFinished(OperationResult result) {
        activity.runOnUiThread(() -> {
            if (!attached || coordinator.isBusy()) return;
            hideOperationStatusBar(result);
            refresh.run();
        });
    }

    private void showOperationStatusBar(OperationCoordinator.ActiveSession session) {
        if (layoutOpStatus == null) return;
        layoutOpStatus.setVisibility(View.VISIBLE);
        if (tvOpPhase != null && session != null) {
            tvOpPhase.setText(activity.getString(R.string.v2_engine_phase, session.request.engineId, operationPhase(session.currentPhase)));
        }
        if (pbOpProgress != null) {
            pbOpProgress.setIndeterminate(true);
        }
    }

    private String operationPhase(String phase) {
        switch (phase.toLowerCase(Locale.ROOT)) {
            case "preparing": case "connect": return activity.getString(R.string.v2_op_phase_connecting);
            case "backup": return activity.getString(R.string.v2_op_phase_backup);
            case "read": case "reading": return activity.getString(R.string.v2_op_phase_reading);
            case "write": case "writing": return activity.getString(R.string.v2_op_phase_writing);
            case "verify": case "verifying": return activity.getString(R.string.v2_op_phase_verifying);
            case "erase": case "erasing": return activity.getString(R.string.v2_op_phase_erasing);
            default: return phase;
        }
    }

    private void updateOperationProgressBar(OperationCoordinator.ProgressEvent event) {
        if (layoutOpStatus == null || event == null) return;
        layoutOpStatus.setVisibility(View.VISIBLE);
        int pct = event.percent();
        if (tvOpPhase != null) {
            String label = operationPhase(event.phase);
            tvOpPhase.setText(pct < 0 ? label : activity.getString(R.string.v2_phase_percent, label, pct));
        }
        if (pbOpProgress != null) {
            if (pct >= 0) {
                pbOpProgress.setIndeterminate(false);
                pbOpProgress.setMax(100);
                pbOpProgress.setProgress(pct);
            } else {
                pbOpProgress.setIndeterminate(true);
            }
        }
    }

    private void hideOperationStatusBar(OperationResult result) {
        if (layoutOpStatus != null) {
            layoutOpStatus.setVisibility(View.GONE);
        }
        if (result != null && tvOpPhase != null) {
            tvOpPhase.setText(result.isSuccess()
                    ? activity.getString(R.string.v2_op_done_ok)
                    : activity.getString(R.string.v2_op_done_fail, result.exitCode));
        }
    }
}
