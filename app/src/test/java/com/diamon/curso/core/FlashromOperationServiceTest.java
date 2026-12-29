package com.diamon.curso.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FlashromOperationServiceTest {

    @Test
    public void fastStopWhileStartPendingDefersStopUntilOnStartCommand() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Reading..."));
        assertEquals(1, state.getPendingStartCount());

        assertEquals(
                FlashromOperationService.LifecycleState.StopAction.WAIT_FOR_START_COMMAND,
                state.requestStop());

        assertTrue(state.onStartCommandCompleted(true, false));
        assertFalse(state.isInForeground());
        assertEquals(0, state.getPendingStartCount());
    }

    @Test
    public void duplicateStartDoesNotLaunchSecondForegroundService() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Reading..."));
        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.WAIT_PENDING,
                state.requestStart("Reading 50%"));
        assertEquals(1, state.getPendingStartCount());
        assertEquals("Reading 50%", state.consumeStartText("Fallback"));

        assertFalse(state.onStartCommandCompleted(true, false));
        assertTrue(state.isInForeground());

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.UPDATE_NOTIFICATION,
                state.requestStart("Writing..."));
        assertEquals(
                FlashromOperationService.LifecycleState.StopAction.STOP_SERVICE,
                state.requestStop());

        state.onDestroyed();
        assertFalse(state.isInForeground());
        assertEquals(0, state.getPendingStartCount());
    }

    @Test
    public void restartBeforePendingOnStartCommandKeepsServiceRunning() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Probe"));
        assertEquals(
                FlashromOperationService.LifecycleState.StopAction.WAIT_FOR_START_COMMAND,
                state.requestStop());
        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.WAIT_PENDING,
                state.requestStart("Read"));
        assertEquals(1, state.getPendingStartCount());
        assertEquals("Read", state.consumeStartText("Fallback"));

        assertFalse(state.onStartCommandCompleted(true, false));
        assertTrue(state.isInForeground());
    }

    @Test
    public void launchFailureClearsPendingStartSoStopDoesNothing() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Read"));
        state.onLaunchFailed();

        assertEquals(0, state.getPendingStartCount());
        assertEquals(
                FlashromOperationService.LifecycleState.StopAction.NONE,
                state.requestStop());
    }

    @Test
    public void rapidRestartSurvivesDestructionOfPreviousInstance() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();
        state.requestStart("Probe");
        assertFalse(state.onStartCommandCompleted(true, false));
        assertEquals(FlashromOperationService.LifecycleState.StopAction.STOP_SERVICE, state.requestStop());

        assertEquals(FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Read"));
        state.onDestroyed();
        assertEquals(1, state.getPendingStartCount());
        assertFalse(state.requestUpdate("Read 10%"));
        assertEquals("Read 10%", state.consumeStartText("Fallback"));
        assertEquals(FlashromOperationService.LifecycleState.StopAction.WAIT_FOR_START_COMMAND,
                state.requestStop());
        assertTrue(state.onStartCommandCompleted(true, false));
    }

    @Test
    public void progressAfterFailedLaunchCannotCreatePhantomStart() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();
        state.requestStart("Read");
        state.onLaunchFailed();
        assertFalse(state.requestUpdate("Read 10%"));
        assertFalse(state.shouldKeepRunning());
        assertEquals(0, state.getPendingStartCount());
        assertEquals(FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Retry"));
        assertFalse(state.onStartCommandCompleted(true, false));
        assertTrue(state.requestUpdate("Read 20%"));
    }

    @Test
    public void foregroundFailureTriggersImmediateStop() {
        FlashromOperationService.LifecycleState state = new FlashromOperationService.LifecycleState();

        assertEquals(
                FlashromOperationService.LifecycleState.StartAction.LAUNCH_FOREGROUND_SERVICE,
                state.requestStart("Read"));
        assertTrue(state.onStartCommandCompleted(false, false));
        assertFalse(state.isInForeground());
        assertFalse(state.shouldKeepRunning());
        assertEquals(0, state.getPendingStartCount());
    }
}
