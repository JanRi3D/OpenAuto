package me.ri3d.openauto.carplay

import org.junit.Assert.*
import org.junit.Test

class ProjectionStartupTest {
    private val scheduled = mutableListOf<Runnable>()
    private val errors = mutableListOf<String>()
    private var connections = 0

    private fun startup(wireless: Boolean = true) = ProjectionStartup(
        wireless,
        schedule = { task, delay ->
            assertEquals(90_000L, delay)
            scheduled.add(task)
        },
        cancel = { scheduled.remove(it) },
        connected = { connections++ },
        expired = { errors.add(it) },
    )

    @Test fun handoffWithoutRecordTimesOutOnceEvenAfterMoreStartRequests() {
        val state = startup()
        state.controlReady()
        state.awaitPicture()
        val timeout = scheduled.single()
        state.awaitPicture()
        assertSame(timeout, scheduled.single())
        timeout.run()
        timeout.run()
        state.frameRendered()
        assertTrue(errors.single().contains("picture"))
        assertEquals(0, connections)
    }

    @Test fun controlAndFrameAreBothRequiredInEitherOrder() {
        for (frameFirst in listOf(false, true)) {
            val state = startup()
            val count = connections
            state.awaitPicture()
            val timeout = scheduled.single()
            if (frameFirst) state.frameRendered() else state.controlReady()
            assertEquals(count, connections)
            if (frameFirst) state.controlReady() else state.frameRendered()
            state.controlReady()
            state.frameRendered()
            state.awaitPicture()
            assertEquals(count + 1, connections)
            assertTrue(scheduled.isEmpty())
            timeout.run()
            assertTrue(errors.isEmpty())
        }
    }

    @Test fun frameWithoutWirelessControlCannotConfirm() {
        val state = startup()
        state.frameRendered()
        scheduled.single().run()
        state.controlReady()
        assertTrue(errors.single().contains("control"))
        assertEquals(0, connections)
    }

    @Test fun lostPictureCannotConfirmAReplacementAndStopCancelsTimers() {
        val state = startup()
        state.frameRendered()
        state.pictureLost()
        state.controlReady()
        assertEquals(0, connections)
        state.frameRendered()
        assertEquals(1, connections)
        state.pictureLost()
        val stale = scheduled.single()
        state.stop()
        assertTrue(scheduled.isEmpty())
        stale.run()
        state.frameRendered()
        assertEquals(1, connections)
        assertTrue(errors.isEmpty())
    }

    @Test fun wiredControlWithoutRecordCannotWaitForever() {
        val state = startup(wireless = false)
        state.controlReady()
        state.awaitPicture()
        scheduled.single().run()
        state.frameRendered()
        assertEquals(0, connections)
        assertTrue(errors.single().contains("picture"))
    }

    @Test fun wiredProjectionNeedsAFrameButNoBluetooth() {
        val state = startup(wireless = false)
        state.awaitPicture()
        assertEquals(0, connections)
        state.frameRendered()
        assertEquals(1, connections)
        assertTrue(scheduled.isEmpty())
    }
}
