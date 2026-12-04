package fr.passerelle.client.feature.files.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class FilesBreadcrumbScrollTest {

    @Test
    fun ignoresUnmeasuredSentinelAndScrollsToEndOnceMeasured() = runTest {
        val maxScrollValues = MutableStateFlow(Int.MAX_VALUE)
        val scrolledTargets = mutableListOf<Int>()

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            followBreadcrumbEndScroll(
                maxScrollValues = maxScrollValues,
                scrollTo = { scrolledTargets.add(it) },
            )
        }

        // Before layout measures the row, ScrollState.maxValue is Int.MAX_VALUE.
        assertEquals(emptyList(), scrolledTargets)

        // First layout measures a deep breadcrumb path that overflows the viewport.
        maxScrollValues.value = 420
        assertEquals(listOf(420), scrolledTargets)

        // Duplicate maxValue emissions do not trigger redundant scrolls.
        maxScrollValues.value = 420
        assertEquals(listOf(420), scrolledTargets)

        // Navigating deeper or narrowing the viewport increases maxValue and scrolls to the new end.
        maxScrollValues.value = 640
        assertEquals(listOf(420, 640), scrolledTargets)

        job.cancel()
    }

    @Test
    fun scrollsToZeroWhenBreadcrumbsFitWithinViewport() = runTest {
        val maxScrollValues = MutableStateFlow(Int.MAX_VALUE)
        val scrolledTargets = mutableListOf<Int>()

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            followBreadcrumbEndScroll(
                maxScrollValues = maxScrollValues,
                scrollTo = { scrolledTargets.add(it) },
            )
        }

        maxScrollValues.value = 0
        assertEquals(listOf(0), scrolledTargets)

        job.cancel()
    }
}
