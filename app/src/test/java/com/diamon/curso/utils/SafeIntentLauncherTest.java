package com.diamon.curso.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ActivityNotFoundException;
import android.content.Intent;

import org.junit.Test;

public class SafeIntentLauncherTest {

    @Test
    public void launchUsesPrimaryWhenAvailable() {
        final int[] calls = {0};
        boolean result = SafeIntentLauncher.launch(
                intent -> calls[0]++,
                new Intent("primary"),
                new Intent("fallback"));
        assertTrue(result);
        assertEquals(1, calls[0]);
    }

    @Test
    public void launchFallsBackWhenPrimaryIsMissing() {
        final int[] calls = {0};
        boolean result = SafeIntentLauncher.launch(
                intent -> {
                    calls[0]++;
                    if (calls[0] == 1) {
                        throw new ActivityNotFoundException("no handler");
                    }
                },
                new Intent("primary"),
                new Intent("fallback"));
        assertTrue(result);
        assertEquals(2, calls[0]);
    }

    @Test
    public void launchReturnsFalseWhenBothAreMissing() {
        final int[] calls = {0};
        boolean result = SafeIntentLauncher.launch(
                intent -> {
                    calls[0]++;
                    throw new ActivityNotFoundException("no handler");
                },
                new Intent("primary"),
                new Intent("fallback"));
        assertFalse(result);
        assertEquals(2, calls[0]);
    }

    @Test
    public void launchTreatsSecurityExceptionAsUnavailable() {
        final int[] calls = {0};
        boolean result = SafeIntentLauncher.launch(
                intent -> {
                    calls[0]++;
                    throw new SecurityException("not exported");
                },
                new Intent("primary"),
                null);
        assertFalse(result);
        assertEquals(1, calls[0]);
    }
}
