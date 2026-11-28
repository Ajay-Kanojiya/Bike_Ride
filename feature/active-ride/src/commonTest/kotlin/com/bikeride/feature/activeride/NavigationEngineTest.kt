package com.bikeride.feature.activeride

import com.bikeride.core.maps.RouteGeometry
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.NavigationStep
import com.bikeride.core.model.SpeedUnit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavigationEngineTest {
    // L-shaped route near the equator: ~1112 m north, then ~1112 m east.
    private val route = RouteGeometry(
        listOf(GeoPoint(0.0, 0.0), GeoPoint(0.01, 0.0), GeoPoint(0.01, 0.01)),
    )
    private val steps = listOf(
        NavigationStep("Head north", "DEPART", 1112, 100, 0.0, 0.0),
        NavigationStep("Turn right onto Ridge Road", "TURN_RIGHT", 1112, 100, 0.01, 0.0),
        NavigationStep("Arrive at Viewpoint", "ARRIVE", 0, 0, 0.01, 0.01),
    )
    private val engine = NavigationEngine(route, steps, routeDurationSec = 200)

    private fun near(expected: Int, actual: Int, tolerance: Int = 15) =
        assertTrue(abs(expected - actual) <= tolerance, "expected ~$expected but was $actual")

    @Test
    fun beforeTheTurnTheRightTurnIsUpcomingWithCountdown() {
        val p = engine.progress(GeoPoint(0.005, 0.0))!!
        assertEquals("Turn right onto Ridge Road", p.upcomingStep?.instruction)
        assertEquals("Arrive at Viewpoint", p.thenStep?.instruction)
        near(556, p.distanceToManeuverMeters)
        near(1668, p.remainingMeters)
        near(150, p.remainingSec, tolerance = 3)
        assertFalse(p.isOffRoute)
    }

    @Test
    fun afterPassingTheTurnTheStepAdvances() {
        val p = engine.progress(GeoPoint(0.01, 0.003))!!
        assertEquals("Arrive at Viewpoint", p.upcomingStep?.instruction)
        near(778, p.distanceToManeuverMeters)
    }

    @Test
    fun farFromTheRouteIsOffRoute() {
        val p = engine.progress(GeoPoint(0.005, 0.002))!!
        assertTrue(p.isOffRoute)
    }

    @Test
    fun voicePromptsFireOncePerThresholdAndNeverGoBackwards() {
        val planner = VoicePromptPlanner()
        val far = engine.progress(GeoPoint(0.0015, 0.0))!! // ~945 m before the turn
        assertNull(planner.nextPrompt(far, SpeedUnit.KMH, "Viewpoint"))

        val at750 = engine.progress(GeoPoint(0.00325, 0.0))!!
        assertEquals("In 750 meters, turn right onto Ridge Road", planner.nextPrompt(at750, SpeedUnit.KMH, "Viewpoint"))
        assertNull(planner.nextPrompt(at750, SpeedUnit.KMH, "Viewpoint"))

        val at150 = engine.progress(GeoPoint(0.00865, 0.0))!!
        assertEquals("In 150 meters, turn right onto Ridge Road", planner.nextPrompt(at150, SpeedUnit.KMH, "Viewpoint"))

        val atTurn = engine.progress(GeoPoint(0.0098, 0.0))!!
        assertEquals("Turn right onto Ridge Road", planner.nextPrompt(atTurn, SpeedUnit.KMH, "Viewpoint"))
        assertNull(planner.nextPrompt(atTurn, SpeedUnit.KMH, "Viewpoint"))
    }

    @Test
    fun jumpingStraightInsideTheLastThresholdSkipsEarlierPrompts() {
        val planner = VoicePromptPlanner()
        val atTurn = engine.progress(GeoPoint(0.0098, 0.0))!!
        assertEquals("Turn right onto Ridge Road", planner.nextPrompt(atTurn, SpeedUnit.KMH, "Viewpoint"))
        val stillClose = engine.progress(GeoPoint(0.0099, 0.0))!!
        assertNull(planner.nextPrompt(stillClose, SpeedUnit.KMH, "Viewpoint"))
    }

    @Test
    fun cameraZoomsOutAtSpeedAndInNearTurnsAndArrival() {
        val fastHighway = NavigationCamera.zoomFor(speedMps = 25.0, distanceToManeuverMeters = 4000, remainingMeters = 30000)
        val slowTown = NavigationCamera.zoomFor(speedMps = 3.0, distanceToManeuverMeters = 4000, remainingMeters = 30000)
        assertEquals(15.5, fastHighway)
        assertEquals(18.0, slowTown)
        assertTrue(slowTown > fastHighway)
        assertEquals(17.5, NavigationCamera.zoomFor(25.0, distanceToManeuverMeters = 250, remainingMeters = 30000))
        assertEquals(18.0, NavigationCamera.zoomFor(25.0, distanceToManeuverMeters = 80, remainingMeters = 30000))
        assertEquals(17.5, NavigationCamera.zoomFor(25.0, distanceToManeuverMeters = 2000, remainingMeters = 400))
    }
}
