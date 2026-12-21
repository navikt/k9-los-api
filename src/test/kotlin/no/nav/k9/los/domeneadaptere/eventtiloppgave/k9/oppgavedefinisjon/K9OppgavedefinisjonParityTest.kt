package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon

import assertk.assertThat
import assertk.assertions.isEqualTo
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.FeltdefinisjonerDto
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetyperDto
import org.junit.jupiter.api.Test

class K9OppgavedefinisjonParityTest {
    @Test
    fun `typesikre K9-definisjoner bevarer metadata og behandlingsadresser fra JSON`() {
        val gamleFeltdefinisjoner = jacksonObjectMapper().readValue(
            lesReferanse("k9-feltdefinisjoner-v2.json"),
            FeltdefinisjonerDto::class.java,
        )

        assertThat(K9Felter.tilDto()).isEqualTo(gamleFeltdefinisjoner)

        val k9FrontendUrl = "https://k9.frontend.test"
        val punsjFrontendUrl = "https://punsj.frontend.test"
        val gamleOppgavetyper = listOf(
            "k9-oppgavetyper-k9sak.json" to k9FrontendUrl,
            "k9-oppgavetyper-k9klage.json" to k9FrontendUrl,
            "k9-oppgavetyper-k9tilbake.json" to k9FrontendUrl,
            "k9-oppgavetyper-k9punsj.json" to punsjFrontendUrl,
        ).flatMap { (resource, frontendUrl) ->
            LosObjectMapper.instance.readValue(
                lesReferanse(resource),
                OppgavetyperDto::class.java,
            ).oppgavetyper.map { oppgavetype ->
                oppgavetype.copy(
                    oppgavebehandlingsUrlTemplate = oppgavetype.oppgavebehandlingsUrlTemplate?.replace(
                        "{baseUrl}",
                        frontendUrl,
                    ),
                )
            }
        }.toSet()

        assertThat(
            K9Oppgavetyper.tilDto(k9FrontendUrl, punsjFrontendUrl)
        ).isEqualTo(
            OppgavetyperDto(
                område = Områder.K9,
                oppgavetyper = gamleOppgavetyper,
            )
        )
    }

    private fun lesReferanse(filnavn: String) = requireNotNull(javaClass.getResource("/k9-definisjoner-før-portering/$filnavn")).readText()
}
