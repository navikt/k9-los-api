package no.nav.k9.los.infrastruktur.abac.cache

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import com.fasterxml.jackson.databind.ObjectMapper
import io.github.smiley4.ktoropenapi.OpenApi
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.jackson.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import no.nav.k9.los.Configuration
import no.nav.k9.los.KoinProfile
import no.nav.k9.los.domeneadaptere.statistikk.OppgavestatistikkTjeneste
import no.nav.k9.los.domeneadaptere.statistikk.StatistikkRepository
import no.nav.k9.los.forvaltningApi
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.abac.PepClient
import no.nav.k9.los.infrastruktur.abac.SifAbacPdpKlient
import no.nav.k9.los.infrastruktur.abac.tilganger.Tilganger
import no.nav.k9.los.infrastruktur.rest.RequestContextService
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import no.nav.k9.los.k9LosOpenApiConfig
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import org.junit.jupiter.api.Test
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated

class PepCacheForvaltningApiTest {
    private val sifAbacPdpKlient = mockk<SifAbacPdpKlient>()
    private val pepCacheService = mockk<PepCacheService>()
    private val jobb = PepCacheLukkedeOppgaverJobb(pepCacheService)

    @Test
    fun `krever drift-tilgang i området i URL-en`() = test {
        giDriftI(Områder.K9)

        operasjoner.forEach { (metode, sti) ->
            assertThat(kall(metode, "ung", sti).status).isEqualTo(HttpStatusCode.Forbidden)
        }
        assertThat(jobb.pågåendeOmråde()).isEqualTo(null)

        assertThat(kall(HttpMethod.Post, "k9", "start-jobb").status).isEqualTo(HttpStatusCode.OK)
        assertThat(jobb.pågåendeOmråde()).isEqualTo(Områder.K9)
    }

    @Test
    fun `drift-tilgang i et annet område enn K9 gir bare tilgang der`() = test {
        giDriftI(Områder.UNGDOMSPROGRAMYTELSEN)
        coEvery { pepCacheService.tellLukkedeOppgaver(Områder.UNGDOMSPROGRAMYTELSEN, any()) } returns 7

        operasjoner.forEach { (metode, sti) ->
            assertThat(kall(metode, "k9", sti).status).isEqualTo(HttpStatusCode.Forbidden)
        }
        assertThat(kall(HttpMethod.Post, "ung", "dry-run").status).isEqualTo(HttpStatusCode.OK)
        coVerify(exactly = 1) { pepCacheService.tellLukkedeOppgaver(any(), any()) }
    }

    @Test
    fun `kan ikke se, stoppe eller erstatte kjøring i et annet område`() = test {
        giDriftI(Områder.K9, Områder.UNGDOMSPROGRAMYTELSEN)
        assertThat(kall(HttpMethod.Post, "ung", "start-jobb").status).isEqualTo(HttpStatusCode.OK)

        assertThat(kall(HttpMethod.Get, "k9", "status").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(kall(HttpMethod.Delete, "k9", "stopp-jobb").status).isEqualTo(HttpStatusCode.NotFound)
        val konflikt = kall(HttpMethod.Post, "k9", "start-jobb")
        assertThat(konflikt.status).isEqualTo(HttpStatusCode.Conflict)
        assertThat(konflikt.bodyAsText()).contains("UNGDOMSPROGRAMYTELSEN")
        assertThat(jobb.pågåendeOmråde()).isEqualTo(Områder.UNGDOMSPROGRAMYTELSEN)

        assertThat(kall(HttpMethod.Get, "ung", "status").status).isEqualTo(HttpStatusCode.OK)
        assertThat(kall(HttpMethod.Delete, "ung", "stopp-jobb").status).isEqualTo(HttpStatusCode.OK)
        assertThat(jobb.status(Områder.UNGDOMSPROGRAMYTELSEN)?.tilstand).isEqualTo(PepCacheLukkedeOppgaverTilstand.STOPPET)
    }

    @Test
    fun `området er dokumentert som path-parameter i forvaltningsspesifikasjonen`() = test {
        val spec = ObjectMapper().readTree(client.get("/k9/los/api/openapi.json").bodyAsText())

        val sti = spec["paths"]["/k9/los/api/forvaltning/{omrade}/pep-cache/lukkede-oppgaver/start-jobb"]
        assertThat(sti).isNotNull()
        assertThat(sti["post"]["parameters"].any { it["name"].textValue() == "omrade" }).isTrue()
    }

    private val operasjoner = listOf(
        HttpMethod.Post to "start-jobb",
        HttpMethod.Post to "dry-run",
        HttpMethod.Get to "status",
        HttpMethod.Delete to "stopp-jobb",
    )

    private fun giDriftI(vararg områder: Områder) {
        coEvery { sifAbacPdpKlient.hentTilganger(any(), any()) } answers {
            Tilganger(
                basis = true,
                kode6 = false,
                oppgavestyring = false,
                reservering = false,
                drift = firstArg<Områder>() in områder,
            )
        }
    }

    private suspend fun ApplicationTestBuilder.kall(metode: HttpMethod, område: String, sti: String) =
        client.request("/k9/los/api/forvaltning/$område/pep-cache/lukkede-oppgaver/$sti") {
            method = metode
            if (metode == HttpMethod.Post) {
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
        }

    private fun test(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        val config = mockk<Configuration>()
        every { config.koinProfile } returns KoinProfile.LOCAL
        application {
            install(KoinIsolated) {
                modules(module {
                    single { config }
                    single<StatistikkRepository> { mockk { every { aktiveDvhOppgavetyper } returns emptyMap() } }
                    single<OppgavestatistikkTjeneste> { mockk() }
                    single<IPepClient> { PepClient(mockk(), sifAbacPdpKlient) }
                    single { RequestContextService(KoinProfile.LOCAL) }
                    single { pepCacheService }
                    single { jobb }
                })
            }
            install(ContentNegotiation) {
                register(ContentType.Application.Json, JacksonConverter(LosObjectMapper.instance))
            }
            install(OpenApi) { k9LosOpenApiConfig() }
            routing { forvaltningApi() }
        }
        block()
    }
}
