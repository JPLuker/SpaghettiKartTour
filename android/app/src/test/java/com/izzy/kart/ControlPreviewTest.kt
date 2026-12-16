package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Test

class ControlPreviewTest {
    @Test fun eachLayoutResolvesItsOwnClip() {
        assertEquals("control-previews/signature.mp4", ControlPreviewView.clipPath(TourSettings.DRIFT_CLASSIC))
        assertEquals("control-previews/tour-steering.mp4", ControlPreviewView.clipPath(TourSettings.DRIFT_TOUR_STEERING))
        assertEquals("control-previews/tour-drifting.mp4", ControlPreviewView.clipPath(TourSettings.DRIFT_TOUR))
        assertEquals("control-previews/tilt.mp4", ControlPreviewView.clipPath(TourSettings.DRIFT_TILT))
    }
}
