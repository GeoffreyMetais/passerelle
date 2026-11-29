package fr.passerelle.client.core.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeBrowserHistoryAdapter : BrowserHistoryAdapter {
    var pushCount: Int = 0
    val goCalls = mutableListOf<Int>()
    var onGoCallback: ((Int) -> Unit)? = null

    override fun pushState() {
        pushCount += 1
    }

    override fun go(delta: Int) {
        goCalls.add(delta)
        onGoCallback?.invoke(delta)
    }
}

class WebBackHistoryCoordinatorTest {

    @Test
    fun `pushing depth 1 then 2 pushes 2 entries and two popstates invoke onBack twice`() {
        val history = FakeBrowserHistoryAdapter()
        val coordinator = WebBackHistoryCoordinator(history)
        var backCalls = 0
        val id = "files"

        coordinator.register(id = id, enabled = true, backDepth = 1, onBack = { backCalls += 1 })
        assertEquals(1, history.pushCount)
        assertEquals(1, coordinator.pushedEntries)

        coordinator.update(id = id, enabled = true, backDepth = 2, onBack = { backCalls += 1 })
        assertEquals(2, history.pushCount)
        assertEquals(2, coordinator.pushedEntries)

        coordinator.onPopState()
        assertEquals(1, backCalls)
        assertEquals(1, coordinator.pushedEntries)

        coordinator.onPopState()
        assertEquals(2, backCalls)
        assertEquals(0, coordinator.pushedEntries)
    }

    @Test
    fun `lifo priority invokes innermost enabled handler on popstate`() {
        val history = FakeBrowserHistoryAdapter()
        val coordinator = WebBackHistoryCoordinator(history)
        val calls = mutableListOf<String>()

        coordinator.register(id = "outer", enabled = true, backDepth = 1, onBack = { calls.add("outer") })
        coordinator.register(id = "inner", enabled = true, backDepth = 1, onBack = { calls.add("inner") })
        assertEquals(2, history.pushCount)

        coordinator.onPopState()
        assertEquals(listOf("inner"), calls)
    }

    @Test
    fun `programmatic depth reduction calls history go and ignores synthetic popstate`() {
        val history = FakeBrowserHistoryAdapter()
        val coordinator = WebBackHistoryCoordinator(history)
        var backCalls = 0
        val id = "files"

        history.onGoCallback = {
            coordinator.onPopState()
        }

        coordinator.register(id = id, enabled = true, backDepth = 2, onBack = { backCalls += 1 })
        assertEquals(2, history.pushCount)
        assertEquals(2, coordinator.pushedEntries)

        coordinator.update(id = id, enabled = false, backDepth = 0, onBack = { backCalls += 1 })
        assertEquals(listOf(-2), history.goCalls)
        assertEquals(0, coordinator.pushedEntries)
        assertEquals(0, backCalls)
    }

    @Test
    fun `disabled handler does not push entries and is skipped on popstate`() {
        val history = FakeBrowserHistoryAdapter()
        val coordinator = WebBackHistoryCoordinator(history)
        val calls = mutableListOf<String>()

        coordinator.register(id = "outer", enabled = true, backDepth = 1, onBack = { calls.add("outer") })
        coordinator.register(id = "disabled", enabled = false, backDepth = 3, onBack = { calls.add("disabled") })

        assertEquals(1, history.pushCount)
        assertEquals(1, coordinator.pushedEntries)

        coordinator.onPopState()
        assertEquals(listOf("outer"), calls)
        assertEquals(0, coordinator.pushedEntries)
    }
}
