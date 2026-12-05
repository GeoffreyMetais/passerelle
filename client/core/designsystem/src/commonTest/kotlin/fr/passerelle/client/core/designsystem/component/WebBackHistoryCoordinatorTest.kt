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

    @Test
    fun `multi-level back navigation pops each level without pushing synthetic entries during popstate`() {
        val history = FakeBrowserHistoryAdapter()
        val coordinator = WebBackHistoryCoordinator(history)
        var depth = 0
        val id = "nav-host"

        fun syncNav(newDepth: Int) {
            depth = newDepth
            coordinator.update(
                id = id,
                enabled = depth > 0,
                backDepth = depth,
                onBack = { syncNav((depth - 1).coerceAtLeast(0)) },
            )
        }

        coordinator.register(
            id = id,
            enabled = false,
            backDepth = 0,
            onBack = { syncNav((depth - 1).coerceAtLeast(0)) },
        )

        // Navigate Racine -> A -> A/B -> A/B/C
        syncNav(1)
        syncNav(2)
        syncNav(3)
        assertEquals(3, history.pushCount)
        assertEquals(emptyList(), history.goCalls)
        assertEquals(3, coordinator.pushedEntries)

        // Three consecutive Back presses walk A/B/C -> A/B -> A -> Racine
        // without ever re-pushing history entries or calling history.go().
        coordinator.onPopState()
        assertEquals(2, depth)
        assertEquals(2, coordinator.pushedEntries)
        assertEquals(3, history.pushCount)
        assertEquals(emptyList(), history.goCalls)

        coordinator.onPopState()
        assertEquals(1, depth)
        assertEquals(1, coordinator.pushedEntries)
        assertEquals(3, history.pushCount)
        assertEquals(emptyList(), history.goCalls)

        coordinator.onPopState()
        assertEquals(0, depth)
        assertEquals(0, coordinator.pushedEntries)
        assertEquals(3, history.pushCount)
        assertEquals(emptyList(), history.goCalls)
    }
}
