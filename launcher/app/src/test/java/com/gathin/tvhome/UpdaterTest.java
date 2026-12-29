package com.gathin.tvhome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdaterTest {
    @Test
    public void onlyAHigherReleaseIsNewer() {
        assertTrue(Updater.isNewer("v1.1.0", "1.0.0"));
        assertTrue(Updater.isNewer("v1.10.0", "1.9.9"));
        assertFalse(Updater.isNewer("v1.1.0", "1.1"));
        assertFalse(Updater.isNewer("v1.0.0", "1.1.0"));
        assertFalse(Updater.isNewer("v2.0.0-rc.1", "1.1.0"));
    }
}
