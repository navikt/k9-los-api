package no.nav.k9.los.tjenester.mock

import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup
import no.nav.k9.los.oppgavemottak.OppgaveV3Tjeneste
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.koin.test.get

class LocalSetupUngTest : AbstractK9LosIntegrationTest() {

    @Test
    fun `mockdata for ungdomsprogramytelsen blir til oppgaver`() {
        get<UngOmrådesetup>().setup()

        localSetup.initUngoppgaver(20)

        val (antallAlle, _) = get<OppgaveV3Tjeneste>().tellAntall()
        assertTrue(antallAlle >= 20) { "Forventet minst 20 oppgaver, fant $antallAlle" }
    }
}
