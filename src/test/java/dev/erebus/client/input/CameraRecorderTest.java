package dev.erebus.client.input;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the buffer that holds the player's own frames. */
class CameraRecorderTest {

    @BeforeEach
    void reset() {
        CameraRecorder.stop();
        CameraRecorder.clear();
    }

    @Test
    void nothingIsCollectedUntilARecordingIsArmed() {
        CameraRecorder.record(1, 2, 3, 0.15f, false);
        assertEquals(0, CameraRecorder.size());
        assertFalse(CameraRecorder.recording());
    }

    @Test
    void theRingKeepsTheNewestFramesInOrder() {
        CameraRecorder.start();
        for (int i = 0; i < CameraRecorder.CAPACITY + 3; i++) {
            CameraRecorder.record(i, i * 0.5f, 0, 0.15f, false);
        }
        List<CameraSample> frames = CameraRecorder.snapshot();
        assertEquals(CameraRecorder.CAPACITY, frames.size());
        assertEquals(3, frames.get(0).atNanos());
        assertEquals(CameraRecorder.CAPACITY + 2, frames.get(frames.size() - 1).atNanos());
        assertEquals(1.5, frames.get(0).dYaw(), 1e-6);
    }

    @Test
    void stoppingKeepsWhatWasRecordedAndIgnoresWhatComesAfter() {
        CameraRecorder.start();
        CameraRecorder.record(10, 1, 0, 0.15f, true);
        CameraRecorder.stop();
        CameraRecorder.record(20, 9, 0, 0.15f, false);
        List<CameraSample> frames = CameraRecorder.snapshot();
        assertEquals(1, frames.size());
        assertTrue(frames.get(0).scoped());
    }

    @Test
    void startingAgainDropsTheOldRecording() {
        CameraRecorder.start();
        CameraRecorder.record(1, 1, 0, 0.15f, false);
        CameraRecorder.start();
        CameraRecorder.record(2, 2, 0, 0.15f, false);
        List<CameraSample> frames = CameraRecorder.snapshot();
        assertEquals(1, frames.size());
        assertEquals(2, frames.get(0).atNanos());
    }
}
