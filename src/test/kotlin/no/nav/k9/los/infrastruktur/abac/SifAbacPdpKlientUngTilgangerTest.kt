package no.nav.k9.los.infrastruktur.abac

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.helse.dusseldorf.oauth2.client.AccessTokenClient
import no.nav.helse.dusseldorf.oauth2.client.AccessTokenResponse
import no.nav.k9.los.Configuration
import no.nav.k9.los.infrastruktur.abac.tilganger.Tilganger
import no.nav.k9.los.infrastruktur.idtoken.IIdToken
import org.junit.jupiter.api.Test

internal class SifAbacPdpKlientUngTilgangerTest {
    private val configuration = mockk<Configuration> {
        every { sifAbacPdpUrl() } returns "http://pdp"
        every { sifAbacPdpScope() } returns "api://pdp/.default"
    }
    private val idToken = mockk<IIdToken> {
        every { value } returns "id-token"
    }
    private val tokens = mockk<AccessTokenClient> {
        every { getOnBehalfOfAccessToken(setOf("api://pdp/.default"), "id-token") } returns
            AccessTokenResponse("obo-token", 3600, "Bearer")
    }

    @Test
    fun `aktivitetspenger henter egne tilganger med OBO-token`() = sjekkTilganger(ung = false)

    @Test
    fun `ungdomsprogramytelsen henter egne tilganger med OBO-token`() = sjekkTilganger(ung = true)

    private fun sjekkTilganger(ung: Boolean) = testApplication {
        externalServices {
            hosts("http://pdp") {
                routing {
                    get("/api/ung/nav-ansatt/v2") {
                        call.request.headers[HttpHeaders.Authorization] shouldBe "Bearer obo-token"
                        call.respondText(
                            """
                            {
                                "brukernavn": "Z123456",
                                "navn": "Testbruker",
                                "kanVeiledeUngdomsprogramytelse": $ung,
                                "kanVeiledeAktivitetspenger": ${!ung},
                                "kanDrifte": true,
                                "erUngdomsprogramveileder": false,
                                "kanBehandleKode6": true,
                                "kanBehandleKode7": false,
                                "kanBehandleKodeEgenAnsatt": false,
                                "funksjonellTid": null,
                                "skalViseDetaljerteFeilmeldinger": false,
                                "ungdomsprogramytelseSaksbehandlerTilgang": {"kanSaksbehandle": ${!ung}},
                                "aktivitetspengerDel1SaksbehandlerTilgang": {"kanSaksbehandle": $ung},
                                "aktivitetspengerDel2SaksbehandlerTilgang": {"kanSaksbehandle": false},
                                "aktuelleYtelser": ["AKTIVITETSPENGER", "UNGDOMSYTELSE"],
                                "kanOppgavestyreAktivitetspenger": true
                            }
                            """.trimIndent(),
                            ContentType.Application.Json,
                        )
                    }
                }
            }
        }
        val klient: ISifAbacPdpKlient = if (ung) {
            SifAbacPdpKlientUngdomsprogramytelsen(configuration, tokens, client)
        } else {
            SifAbacPdpKlientAktivitetspenger(configuration, tokens, client)
        }

        klient.hentTilganger(idToken) shouldBe Tilganger(
            basis = true,
            kode6 = true,
            oppgavestyring = !ung,
            reservering = false,
            drift = true,
        )
        verify(exactly = 1) { tokens.getOnBehalfOfAccessToken(setOf("api://pdp/.default"), "id-token") }
        verify(exactly = 0) { tokens.getClientCredentialsAccessToken(any()) }
    }

    @Test
    fun `aktivitetspenger videreforer HTTP-feil`() = sjekkHttpFeil(ung = false)

    @Test
    fun `ungdomsprogramytelsen videreforer HTTP-feil`() = sjekkHttpFeil(ung = true)

    private fun sjekkHttpFeil(ung: Boolean) = testApplication {
        externalServices {
            hosts("http://pdp") {
                routing {
                    get("/api/ung/nav-ansatt/v2") {
                        call.respond(HttpStatusCode.ServiceUnavailable)
                    }
                }
            }
        }
        val klient: ISifAbacPdpKlient = if (ung) {
            SifAbacPdpKlientUngdomsprogramytelsen(configuration, tokens, client)
        } else {
            SifAbacPdpKlientAktivitetspenger(configuration, tokens, client)
        }

        shouldThrow<SifAbacPdpHttpException> { klient.hentTilganger(idToken) }
    }
}
