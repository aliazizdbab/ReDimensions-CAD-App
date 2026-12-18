package com.redimensions.cad

import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.engine.snap.SpatialIndex
import com.redimensions.cad.engine.snap.VectorSnapEngine
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.ImperialFormat
import com.redimensions.cad.model.MeasurementUnit
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import com.redimensions.cad.model.UnitFormatter
import com.redimensions.cad.util.GitHubUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class CadEngineUnitTest {

    @Test
    fun calibrationAndInstantUnitConversion() {
        // 200 doc units = 1000 mm (1 meter)
        val cal = CalibrationProfile.fromTwoPoints(
            name = "1:100",
            p1 = Vec2(0.0, 0.0),
            p2 = Vec2(200.0, 0.0),
            realValue = 1.0,
            unit = MeasurementUnit.M
        )
        val lenMm = cal.docLengthToMm(Vec2(0.0, 0.0), Vec2(100.0, 0.0))
        assertEquals(500.0, lenMm, 1e-6)
        assertEquals("500.00 mm", UnitFormatter.formatLength(lenMm, MeasurementUnit.MM, 2))
        assertEquals("50.00 cm", UnitFormatter.formatLength(lenMm, MeasurementUnit.CM, 2))
        assertEquals("0.50 m", UnitFormatter.formatLength(lenMm, MeasurementUnit.M, 2))
    }

    @Test
    fun imperialFractionsAndFeetInchesFormatting() {
        // 10' 4 1/2" = 124.5 inches = 3162.3 mm
        val mm = 124.5 * 25.4
        assertEquals(
            "10' 4 1/2\"",
            UnitFormatter.formatLength(mm, MeasurementUnit.FT, 2, ImperialFormat.FEET_INCHES_16)
        )
        // 3/16 inch
        val mmSmall = (3.0 / 16.0) * 25.4
        assertEquals(
            "3/16\"",
            UnitFormatter.formatLength(mmSmall, MeasurementUnit.IN, 2, ImperialFormat.FRACTION_16)
        )
    }

    @Test
    fun threePointCircleExactFit() {
        // Circle centered at (10, 20) with radius 5
        val fit = GeometryMath.circleFromThreePoints(
            Vec2(15.0, 20.0),
            Vec2(10.0, 25.0),
            Vec2(5.0, 20.0)
        )
        assertNotNull(fit)
        assertEquals(10.0, fit!!.center.x, 1e-6)
        assertEquals(20.0, fit.center.y, 1e-6)
        assertEquals(5.0, fit.radius, 1e-6)
    }

    @Test
    fun angleAndPolygonAreaMath() {
        val rightAngle = GeometryMath.angleThreePointsDeg(Vec2(10.0, 0.0), Vec2(0.0, 0.0), Vec2(0.0, 10.0))
        assertEquals(90.0, rightAngle, 1e-6)

        val squareArea = GeometryMath.polygonAreaDoc(
            listOf(Vec2(0.0, 0.0), Vec2(10.0, 0.0), Vec2(10.0, 10.0), Vec2(0.0, 10.0))
        )
        assertEquals(100.0, squareArea, 1e-6)
    }

    @Test
    fun vectorOsnapEndpointIntersectionAndCenter() {
        val entities = listOf(
            VectorEntity.Line(Vec2(0.0, 0.0), Vec2(100.0, 100.0)),
            VectorEntity.Line(Vec2(0.0, 100.0), Vec2(100.0, 0.0)),
            VectorEntity.Circle(Vec2(200.0, 200.0), 40.0)
        )
        val index = SpatialIndex(entities, BoundingBox(0.0, 0.0, 250.0, 250.0))
        val engine = VectorSnapEngine()
        val modes = SnapMode.entries.toSet()

        // Intersection at (50, 50)
        val interSnap = engine.findSnap(Vec2(51.0, 49.0), 10.0, index, modes, emptySet())
        assertNotNull(interSnap)
        assertEquals(SnapMode.INTERSECTION, interSnap!!.mode)
        assertEquals(50.0, interSnap.point.x, 1e-5)
        assertEquals(50.0, interSnap.point.y, 1e-5)

        // Circle center at (200, 200)
        val centerSnap = engine.findSnap(Vec2(201.5, 199.0), 10.0, index, modes, emptySet())
        assertNotNull(centerSnap)
        assertEquals(SnapMode.CENTER, centerSnap!!.mode)
        assertEquals(40.0, centerSnap.sourceCircleRadius!!, 1e-5)
    }

    @Test
    fun githubVersionComparisonWorks() {
        assertTrue(GitHubUpdateManager.isNewerVersion("v1.0.2", "1.0.0"))
        assertTrue(GitHubUpdateManager.isNewerVersion("v1.0.10", "1.0.2"))
        assertTrue(GitHubUpdateManager.isNewerVersion("v1.1.0", "1.0.9"))
        assertFalse(GitHubUpdateManager.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(GitHubUpdateManager.isNewerVersion("v1.0.1", "1.0.2"))
    }
}
