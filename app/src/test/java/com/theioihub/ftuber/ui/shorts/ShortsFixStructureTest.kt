package com.theioihub.ftuber.ui.shorts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM-testable pins for the two on-device QA fixes: the tap-only overlay must
 * leave drags to the pager, and the comments panel must live in the same window
 * as the Media3 surface. Visual behaviour is verified on the device.
 */
class ShortsFixStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun shortsTapTarget_detectsTapsWithoutClaimingDrags() {
        val screen = source(SCREEN)
        val tapTarget = screen.substringAfter("val tapLabel =", "").substringBefore("if (!chromeHidden)")

        assertTrue("tap target must use pointerInput", tapTarget.contains(".pointerInput(Unit)"))
        assertTrue("tap target must use detectTapGestures", tapTarget.contains("detectTapGestures("))
        assertTrue("tap must be handled by onTap", tapTarget.contains("onTap = {"))
        assertFalse("a full-size clickable steals drags from the pager", tapTarget.contains(".clickable"))
        assertTrue("semantics description must survive", tapTarget.contains(".semantics { contentDescription = tapLabel }"))
        assertTrue("hidden chrome tap restores controls", tapTarget.contains("chromeHidden = false"))
        assertTrue("normal tap toggles controls", tapTarget.contains("controlsVisible = !controlsVisible"))
        assertTrue("normal tap pokes the interaction tick", tapTarget.contains("interactionTick += 1"))
        assertTrue(screen.contains("import androidx.compose.foundation.gestures.detectTapGestures"))
        assertTrue(screen.contains("import androidx.compose.ui.input.pointer.pointerInput"))
    }

    @Test
    fun shortsComments_sheetIsAnInWindowOverlay() {
        val sheet = source(SHEET)

        assertFalse("ModalBottomSheet opens a separate window", sheet.contains("ModalBottomSheet("))
        assertFalse(sheet.contains("rememberModalBottomSheetState"))
        assertTrue("overlay must fill the screen", sheet.contains(".fillMaxSize()"))
        assertTrue("overlay must draw a scrim", sheet.contains(".background(Color.Black.copy(alpha = 0.6f))"))
        assertTrue("panel must be full height", sheet.contains(".fillMaxHeight()"))
        assertTrue("panel must be opaque", sheet.contains(".background(MaterialTheme.colorScheme.surface)"))
        assertTrue("back must dismiss the sheet first", sheet.contains("BackHandler { onDismiss() }"))
        assertTrue("load must still run", sheet.contains("LaunchedEffect(Unit) { viewModel.load() }"))
        assertTrue("empty state must still be shown", sheet.contains("R.string.shorts_comments_empty"))
    }

    @Test
    fun shortsComments_sheetGetsNonNullableVideoIdAndDoesNotNavigate() {
        val screen = source(SCREEN)
        val commentsClick =
            screen
                .substringAfter("label = currentEngagement?.commentCountText", "")
                .substringBefore("RailAction(", "")

        assertTrue("comments click must freeze the target video id", commentsClick.contains("commentsTarget = current.id to"))
        assertTrue("comments click must open the sheet", commentsClick.contains("showComments = true"))
        assertFalse("comments must not push a navigation route", commentsClick.contains("navigate("))

        val sheetCall = screen.substringAfter("if (showComments)", "")
        assertTrue("sheet must be composed with a non-null video id", sheetCall.contains("if (videoId != null)"))
        assertTrue("blank params must be allowed", sheetCall.contains("currentEngagement?.commentParams.orEmpty()"))
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()

    private companion object {
        const val SCREEN = "app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsScreen.kt"
        const val SHEET = "app/src/main/java/com/theioihub/ftuber/ui/shorts/ShortsCommentsSheet.kt"
    }
}
