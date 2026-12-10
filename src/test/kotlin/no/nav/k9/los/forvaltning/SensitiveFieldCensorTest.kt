package no.nav.k9.los.forvaltning

import no.nav.k9.los.domeneadaptere.statistikk.Aktør
import no.nav.k9.los.domeneadaptere.statistikk.SensitiveFieldCensor
import no.nav.k9.los.domeneadaptere.statistikk.avp.AvpBehandling
import no.nav.k9.los.domeneadaptere.statistikk.k9.K9Behandling
import no.nav.k9.los.domeneadaptere.statistikk.k9.Sak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SensitiveFieldCensorTest {

    @Test
    fun `censors only annotated fields and preserves unannotated AVP properties`() {
        val behandling = AvpBehandling(
            behandlingId = "behandling-1",
            søkersAktørId = Aktør(123L, "Søker", "Søker"),
            saksnummer = "sak-1",
            beslutter = "Z123",
            saksbehandler = "Z456",
            ansvarligEnhetKode = "1234",
        )

        val censored = SensitiveFieldCensor.censor(behandling)

        assertEquals(Aktør(123L, "Søker", "Søker"), censored.søkersAktørId)
        assertEquals("Z123", censored.beslutter)
        assertEquals("Z456", censored.saksbehandler)
        assertEquals("2103", censored.ansvarligEnhetKode)
        assertEquals("sak-1", censored.saksnummer)
        assertEquals("behandling-1", censored.behandlingId)
    }

    @Test
    fun `censors annotated numeric fields and preserves unannotated actor list`() {
        val sak = Sak(
            saksnummer = "sak-1",
            aktorId = 123L,
            aktorer = listOf(Aktør(123L, "Søker", "Søker")),
        )

        val censored = SensitiveFieldCensor.censor(sak)

        assertEquals(-5L, censored.aktorId)
        assertEquals(listOf(Aktør(123L, "Søker", "Søker")), censored.aktorer)
        assertEquals("sak-1", censored.saksnummer)
    }

    @Test
    fun `preserves null unannotated properties and censors responsible unit`() {
        val behandling = AvpBehandling(
            behandlingId = "behandling-1",
            søkersAktørId = Aktør(123L, "Søker", "Søker"),
            beslutter = null,
            saksbehandler = null,
            ansvarligEnhetKode = "1234",
        )

        val censored = SensitiveFieldCensor.censor(behandling)

        assertNull(censored.beslutter)
        assertNull(censored.saksbehandler)
        assertEquals("2103", censored.ansvarligEnhetKode)
        assertEquals("behandling-1", censored.behandlingId)
    }

    @Test
    fun `preserves unannotated K9 properties and censors responsible unit`() {
        val behandling = K9Behandling(
            behandlingId = "behandling-1",
            beslutter = "Z456",
            saksbehandler = "Z123",
            behandlingOpprettetAv = "Z789",
            ansvarligEnhetKode = "1234",
        )

        val censored = SensitiveFieldCensor.censor(behandling)

        assertEquals("Z456", censored.beslutter)
        assertEquals("Z123", censored.saksbehandler)
        assertEquals("Z789", censored.behandlingOpprettetAv)
        assertEquals("2103", censored.ansvarligEnhetKode)
        assertEquals("behandling-1", censored.behandlingId)
    }
}
