package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VoiceSearchTest {
    @Test
    public void trailingPunctuationIsDropped() {
        assertEquals("Le Bureau des légendes", VoiceSearch.clean(" Le Bureau des légendes. "));
        assertEquals("qui a tué Roger", VoiceSearch.clean("qui a tué Roger ?"));
        assertEquals("", VoiceSearch.clean(" . "));
    }

    @Test
    public void theTokenOnlyGoesOverTls() {
        assertTrue(VoiceSearch.validServer("https://voice.example"));
        assertFalse(VoiceSearch.validServer("http://voice.example"));
        assertFalse(VoiceSearch.validServer("https://"));
    }

    @Test
    public void aTrailingSlashDoesNotDoubleThePath() {
        assertEquals("https://voice.example/api/v1/transcribe", VoiceSearch.endpoint("https://voice.example/", "/api/v1/transcribe"));
    }

    @Test
    public void allZeroesIsAMutedMicrophone() {
        assertTrue(VoiceSearch.silent(new byte[320]));
        assertFalse(VoiceSearch.silent(new byte[] {0, 0, 1, 0}));
    }
}
