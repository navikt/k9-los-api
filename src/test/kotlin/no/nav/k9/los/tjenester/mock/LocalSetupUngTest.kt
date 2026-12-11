package no.nav.k9.los.tjenester.mock

import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavemottak.OppgaveV3Tjeneste
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.ung.kodeverk.behandling.BehandlingType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.test.get

class LocalSetupUngTest : AbstractK9LosIntegrationTest() {

    @BeforeEach
    fun setup() {
        get<UngOmrådesetup>().setup()
    }

    @Test
    fun `mockdata for ungdomsprogramytelsen blir til oppgaver`() {
        localSetup.initUngoppgaver(20)

        val (antallAlle, _) = get<OppgaveV3Tjeneste>().tellAntall()
        assertTrue(antallAlle >= 20) { "Forventet minst 20 oppgaver, fant $antallAlle" }
    }

    @Test
    fun `mockdata for klager i ungdomsprogramytelsen blir til oppgaver`() {
        localSetup.initUngKlageoppgaver(10)

        val antall = get<OppgaveQueryService>()
            .tellOppgaver(Områder.UNGDOMSPROGRAMYTELSEN, BehandlingType.KLAGE, BehandlingType.ANKE)
        assertEquals(10L, antall)
    }

    @Test
    fun `mockdata for tilbakekreving i ungdomsprogramytelsen blir til oppgaver`() {
        localSetup.initUngTilbakeoppgaver(10)

        val antall = get<OppgaveQueryService>().tellOppgaver(
            Områder.UNGDOMSPROGRAMYTELSEN, BehandlingType.TILBAKEKREVING, BehandlingType.REVURDERING_TILBAKEKREVING,
        )
        assertEquals(10L, antall)
    }
}
