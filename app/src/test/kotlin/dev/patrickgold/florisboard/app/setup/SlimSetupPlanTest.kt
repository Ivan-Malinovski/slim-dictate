// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.app.setup

import dev.patrickgold.florisboard.dictate.provider.LocalModelCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SlimSetupPlanTest {
    private val fluidThenUltra = listOf(LocalModelCatalog.FLUID_SPEECH_PRO, LocalModelCatalog.PARAKEET_ULTRA)

    @Test fun danishIsOfferedFluidFirst() = assertEquals(fluidThenUltra, SlimSetupPlan.modelPicks("da"))
    @Test fun regionIsIgnored() = assertEquals(fluidThenUltra, SlimSetupPlan.modelPicks("en-GB"))
    @Test fun germanIsOfferedFluidFirst() = assertEquals(fluidThenUltra, SlimSetupPlan.modelPicks("de_DE"))
    @Test fun otherLanguagesKeepUpstreamsPicks() =
        assertEquals(LocalModelCatalog.onboardingPicks("ja"), SlimSetupPlan.modelPicks("ja"))

    @Test fun aRunningServiceWins() =
        assertEquals(ServiceStatus.Running, SlimSetupPlan.serviceStatus(enabled = false, running = true, waitedLongEnough = true))
    @Test fun aServiceThatIsOff() =
        assertEquals(ServiceStatus.Off, SlimSetupPlan.serviceStatus(enabled = false, running = false, waitedLongEnough = true))
    @Test fun anEnabledServiceGetsAMoment() =
        assertEquals(ServiceStatus.Starting, SlimSetupPlan.serviceStatus(enabled = true, running = false, waitedLongEnough = false))
    @Test fun thenItCountsAsStalled() =
        assertEquals(ServiceStatus.Stalled, SlimSetupPlan.serviceStatus(enabled = true, running = false, waitedLongEnough = true))

    @Test fun everythingMissingIsListedInStepOrder() = assertEquals(
        listOf(SlimMissing.Model, SlimMissing.Microphone, SlimMissing.Service),
        SlimSetupPlan.missing(modelReady = false, micGranted = false, service = ServiceStatus.Off),
    )
    @Test fun aStalledServiceIsMissing() = assertEquals(
        listOf(SlimMissing.Service),
        SlimSetupPlan.missing(modelReady = true, micGranted = true, service = ServiceStatus.Stalled),
    )
    @Test fun aStartingServiceIsNotReportedYet() = assertEquals(
        emptyList(),
        SlimSetupPlan.missing(modelReady = true, micGranted = true, service = ServiceStatus.Starting),
    )

    @Test fun opensOnAFreshPhone() = assertTrue(SlimSetupPlan.opensAtStart(done = false, savedStep = 0, nothingMissing = false))
    @Test fun staysClosedAfterAnUpdate() = assertFalse(SlimSetupPlan.opensAtStart(done = false, savedStep = 0, nothingMissing = true))
    @Test fun resumesAnUnfinishedSetup() = assertTrue(SlimSetupPlan.opensAtStart(done = false, savedStep = 4, nothingMissing = true))
    @Test fun staysClosedOnceDone() = assertFalse(SlimSetupPlan.opensAtStart(done = true, savedStep = 0, nothingMissing = false))

    @Test fun showsTheStepAskedFor() =
        assertEquals(SlimStep.Accessibility, SlimSetupPlan.firstStep(requested = 3, done = true, savedStep = 0))
    @Test fun resumesWhereItStopped() =
        assertEquals(SlimStep.Cleanup, SlimSetupPlan.firstStep(requested = -1, done = false, savedStep = 4))
    @Test fun startsOverOnceDone() =
        assertEquals(SlimStep.Welcome, SlimSetupPlan.firstStep(requested = -1, done = true, savedStep = 4))
    @Test fun ignoresAStepThatDoesNotExist() =
        assertEquals(SlimStep.Welcome, SlimSetupPlan.firstStep(requested = 99, done = false, savedStep = 99))

    @Test fun readsTheKeyCheck() {
        assertEquals(KeyCheck.Rejected, SlimSetupPlan.keyCheck(401))
        assertEquals(KeyCheck.Rejected, SlimSetupPlan.keyCheck(403))
        assertEquals(KeyCheck.NoCredit, SlimSetupPlan.keyCheck(402))
        assertEquals(KeyCheck.Failed(500), SlimSetupPlan.keyCheck(500))
        assertEquals(KeyCheck.Failed(null), SlimSetupPlan.keyCheck(null))
    }

    @Test fun cleansAPastedKey() = assertEquals("sk-or-made-up", SlimSetupPlan.cleanKey("  sk-or-made\n-up \n"))
    @Test fun masksTheMiddleOfAKey() = assertEquals("sk-or-…wxyz", SlimSetupPlan.maskKey("sk-or-v1-made-up-key-wxyz"))
    @Test fun hidesAShortKeyEntirely() = assertEquals("••••", SlimSetupPlan.maskKey("sk-or-short"))
}
