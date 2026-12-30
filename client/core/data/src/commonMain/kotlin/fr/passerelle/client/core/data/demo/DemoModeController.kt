package fr.passerelle.client.core.data.demo

import kotlinx.coroutines.flow.StateFlow

/**
 * Controls lifecycle actions specific to client-side Demo Mode.
 *
 * Registered in Koin only when the app is built in demo mode.
 */
interface DemoModeController {
    /** Monotonically increasing counter incremented each time [resetDemo] runs. */
    val resetVersion: StateFlow<Int>

    /** Clears persisted demo edits and restores the initial sample dataset. */
    fun resetDemo()
}
