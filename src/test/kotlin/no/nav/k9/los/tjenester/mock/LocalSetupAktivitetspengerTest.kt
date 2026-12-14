package no.nav.k9.los.tjenester.mock

import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavemottak.OppgaveV3Tjeneste
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.ung.kodeverk.behandling.BehandlingType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.test.get
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.AvpOmrådesetup as AktOmrådesetup

class LocalSetupAktivitetspengerTest : AbstractK9LosIntegrationTest() {

    @BeforeEach
    fun setup() {
        get<AktOmrådesetup>().setup()
    }

    @Test
    fun `mockdata for aktivitetspenger blir til oppgaver`() {
        localSetup.initAktivitetspengeroppgaver(20)

        val (antallAlle, _) = get<OppgaveV3Tjeneste>().tellAntall()
        assertTrue(antallAlle >= 20) { "Forventet minst 20 oppgaver, fant $antallAlle" }
    }

    @Test
    fun `mockdata for tilbakekreving i aktivitetspenger blir til oppgaver`() {
        localSetup.initAktivitetspengerTilbakeoppgaver(10)

        val antall = get<OppgaveQueryService>().tellOppgaver(
            Områder.AKTIVITETSPENGER, BehandlingType.TILBAKEKREVING, BehandlingType.REVURDERING_TILBAKEKREVING,
        )
        assertEquals(10L, antall)
    }
}
