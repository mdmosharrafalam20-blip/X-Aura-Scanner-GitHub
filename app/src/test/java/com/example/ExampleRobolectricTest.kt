package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.MathSolveResult
import com.example.data.solver.PlaceholderMathSolverRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("X AURA Scanner", appName)
    }

    @Test
    fun `placeholder solver rejects blank blurry image and solves high contrast image`() = runTest {
        val solver = PlaceholderMathSolverRepository()

        val blankBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val blankResult = solver.solveMathImage(blankBitmap)
        assertTrue(blankResult is MathSolveResult.Error)

        val equationBitmap = Bitmap.createBitmap(300, 140, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            val canvas = Canvas(this)
            val paint = Paint().apply {
                color = Color.BLACK
                textSize = 48f
                isAntiAlias = true
            }
            canvas.drawText("2x + 3 = 9", 24f, 80f, paint)
        }
        val validResult = solver.solveMathImage(equationBitmap)
        assertTrue(validResult is MathSolveResult.Success)
        val solution = (validResult as MathSolveResult.Success).solution
        assertTrue(solution.steps.isNotEmpty())
        assertTrue(solution.isSamplePreview)
    }
}
